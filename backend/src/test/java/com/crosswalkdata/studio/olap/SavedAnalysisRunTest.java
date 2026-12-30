/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.olap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.olap4j.OlapConnection;
import org.olap4j.OlapException;
import org.olap4j.OlapStatement;
import com.crosswalkdata.studio.analysis.AnalysisExecutor;
import org.pentaho.studio.mdx.CubeModel;
import org.pentaho.studio.mdx.SavedAnalysis;
import org.pentaho.studio.render.PivotLayout;
import org.pentaho.studio.render.StudioParams;
import org.pentaho.studio.render.TableData;
import org.pentaho.studio.render.TableRenderer;
import org.pentaho.studio.util.Json;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CWBA-427: a schedule builds a saved analysis's query from its definition. Files with the query an older version saved
 * (old-exec.json) show the rows the screen shows today, whose queries and answers totals-golden.json holds.
 */
class SavedAnalysisRunTest {
  private static final LocalDate TODAY = LocalDate.of( 2004, 2, 3 );
  private static JsonNode golden;
  private static JsonNode old;

  private static ClassLoader before;

  @BeforeAll
  static void start() throws Exception {
    golden = Json.parse( Files.readString( Path.of( "src/test/resources/totals-golden.json" ) ) );
    old = Json.parse( Files.readString( Path.of( "src/test/resources/old-exec.json" ) ) ).path( "exec" );
    TotalsDb.open();
    before = ServerJars.enter();
  }

  @AfterAll
  static void stop() throws Exception {
    ServerJars.leave( before );
  }

  /** The plugin on the test's cubes, as a user with this role. */
  private static class Plugin extends AnalysisExecutor {
    private final String role;

    Plugin( String role ) {
      this.role = role;
    }

    @Override
    protected OlapConnection connect( String catalog ) throws Exception {
      return TotalsDb.connect( role, "" );
    }

    @Override
    protected JsonNode describe( String catalog, String cube ) throws Exception {
      return Json.MAPPER.valueToTree( TotalsGoldenTest.resource( role ).describeCube( catalog, cube ) );
    }
  }

  /** Data rows: the innermost label, then the values. */
  private static List<List<Object>> rows( TableData t ) {
    List<List<Object>> out = new ArrayList<>();
    for ( TableData.Row r : t.rows ) {
      if ( r.kind == TableData.RowKind.DATA ) {
        List<Object> row = new ArrayList<>();
        row.add( r.cells.get( t.labelColumns - 1 ) );
        row.addAll( r.raw.subList( t.labelColumns, r.raw.size() ) );
        out.add( row );
      }
    }
    return out;
  }

  /** The same from the screen's own query and Mondrian's answer. */
  private static List<List<Object>> screen( JsonNode result ) {
    List<List<Object>> out = new ArrayList<>();
    for ( int i = 0; i < result.path( "rows" ).size(); i++ ) {
      List<Object> row = new ArrayList<>();
      JsonNode members = result.path( "rows" ).get( i );
      row.add( members.get( members.size() - 1 ).path( "c" ).asText() );
      result.path( "cells" ).get( i ).forEach( c -> row.add( c.path( 0 ).isNumber() ? c.path( 0 ).asDouble() : null ) );
      out.add( row );
    }
    return out;
  }

  private static ObjectNode file( JsonNode c ) {
    ObjectNode file = c.path( "spec" ).deepCopy();
    file.set( "exec", old.path( c.path( "name" ).asText() ) );
    return file;
  }

  @TestFactory
  List<DynamicTest> anOldFileShowsWhatTheScreenShows() {
    List<DynamicTest> tests = new ArrayList<>();
    for ( JsonNode c : golden.path( "cases" ) ) {
      if ( old.has( c.path( "name" ).asText() ) ) {
        tests.add( DynamicTest.dynamicTest( c.path( "name" ).asText(), () -> {
          TableData t = new Plugin( c.path( "role" ).isTextual() ? c.path( "role" ).asText() : null ).runSaved( file( c ), StudioParams.none(), TODAY );
          assertEquals( screen( c.path( "results" ).get( 0 ) ), rows( t ) );
        } ) );
      }
    }
    assertTrue( tests.size() >= 10, tests.size() + " cases" );
    return tests;
  }

  /** CWBA-449: subtotals, total columns and all, as the browser lays them out. */
  @TestFactory
  List<DynamicTest> theServersTableIsTheScreens() {
    List<DynamicTest> tests = new ArrayList<>();
    for ( JsonNode c : golden.path( "cases" ) ) {
      tests.add( DynamicTest.dynamicTest( c.path( "name" ).asText(), () -> {
        TableData t = new Plugin( c.path( "role" ).isTextual() ? c.path( "role" ).asText() : null ).runSaved( c.path( "spec" ), StudioParams.none(), TODAY );
        if ( c.path( "measures" ).isArray() ) {
          // a dashboard's period gives its measures a formula that a file doesn't keep
          assertEquals( c.path( "layout" ).path( "labels" ).size(), t.pivot.labels.size() );
          return;
        }
        PivotLayout screen = Json.MAPPER.convertValue( c.path( "layout" ), PivotLayout.class );
        assertEquals( Json.MAPPER.valueToTree( screen ).toPrettyString(), Json.MAPPER.valueToTree( t.pivot ).toPrettyString() );
      } ) );
    }
    return tests;
  }

  /** A query stored before CWBA-449 has no subtotals: the plain rows are drawn, and the reader is told. */
  @Test
  void aStoredQueryWithoutItsTotalsGivesPlainRows() throws Exception {
    JsonNode c = named( "subtotals on an unfiltered" );
    ObjectNode current = c.path( "spec" ).deepCopy();
    ObjectNode exec = SavedAnalysis.exec( current, new CubeModel( new Plugin( null ).describe( "", current.path( "cube" ).asText() ) ), TODAY );
    current.set( "exec", exec );
    current.put( "version", 2 ); // so that the stored query runs
    TableData whole = new Plugin( null ).runSaved( current, StudioParams.none(), TODAY );
    assertNull( whole.notice );
    assertTrue( whole.pivot.rows.stream().anyMatch( r -> "subtotal".equals( r.kind ) ) );
    exec.remove( "totals" );
    TableData t = new Plugin( null ).runSaved( current, StudioParams.none(), TODAY );
    assertNull( t.pivot );
    assertEquals( rows( whole ), rows( t ) );
    assertEquals( SavedAnalysis.MAY_DIFFER, t.notice );
  }

  /** The connection, on which statements that {@code broken} picks fail as a database might. */
  private static OlapConnection failing( OlapConnection con, Predicate<String> broken ) {
    return (OlapConnection) Proxy.newProxyInstance( SavedAnalysisRunTest.class.getClassLoader(), new Class<?>[] { OlapConnection.class }, ( p, m, a ) -> {
      Object out = call( con, m, a );
      return !"createStatement".equals( m.getName() ) ? out
        : Proxy.newProxyInstance( SavedAnalysisRunTest.class.getClassLoader(), new Class<?>[] { OlapStatement.class }, ( q, n, b ) -> {
          if ( "executeOlapQuery".equals( n.getName() ) && broken.test( String.valueOf( b[ 0 ] ) ) ) {
            throw new OlapException( "the database stopped answering" );
          }
          return call( out, n, b );
        } );
    } );
  }

  private static Object call( Object on, Method m, Object[] args ) throws Throwable {
    try {
      return m.invoke( on, args );
    } catch ( InvocationTargetException e ) {
      throw e.getCause();
    }
  }

  private static String text( byte[] pdf ) throws Exception {
    StringBuilder out = new StringBuilder();
    PdfReader reader = new PdfReader( pdf );
    for ( int i = 1; i <= reader.getNumberOfPages(); i++ ) {
      out.append( new PdfTextExtractor( reader ).getTextFromPage( i ) ).append( ' ' );
    }
    return out.toString().replaceAll( "\\s+", " " );
  }

  /** Nobody watches a scheduled PDF, so the reader is told (CWBA-449); a CSV file holds nothing but the table. */
  private static void told( TableData t, String sentence ) throws Exception {
    assertEquals( sentence, t.notice );
    assertFalse( t.saveAgain, "saving it again doesn't help" );
    ByteArrayOutputStream pdf = new ByteArrayOutputStream();
    TableRenderer.pdf( t, pdf );
    assertTrue( text( pdf.toByteArray() ).contains( sentence ), text( pdf.toByteArray() ) );
    ByteArrayOutputStream csv = new ByteArrayOutputStream();
    TableRenderer.csv( t, csv );
    assertFalse( csv.toString( StandardCharsets.UTF_8 ).contains( sentence ) );
  }

  @Test
  void theReaderIsToldWhenTotalsFail() throws Exception {
    JsonNode spec = named( "subtotals on an unfiltered" ).path( "spec" );
    TableData whole = new Plugin( null ).runSaved( spec, StudioParams.none(), TODAY );
    ObjectNode exec = SavedAnalysis.exec( spec, new CubeModel( new Plugin( null ).describe( "", spec.path( "cube" ).asText() ) ), TODAY );
    Set<String> subtotals = new HashSet<>();
    exec.path( "totals" ).forEach( q -> {
      if ( q.path( "rows" ).isInt() ) {
        subtotals.add( q.path( "mdx" ).asText() );
      }
    } );
    assertFalse( subtotals.isEmpty() );
    for ( Predicate<String> broken : List.<Predicate<String>>of( subtotals::contains, exec.path( "totalsMdx" ).asText()::equals ) ) {
      boolean[] failed = new boolean[ 1 ];
      TableData t = new Plugin( null ) {
        @Override
        protected OlapConnection connect( String catalog ) throws Exception {
          return failing( super.connect( catalog ), mdx -> broken.test( mdx ) && ( failed[ 0 ] = true ) );
        }
      }.runSaved( spec, StudioParams.none(), TODAY );
      assertTrue( failed[ 0 ], "the query ran" );
      assertEquals( rows( whole ), rows( t ) );
      assertEquals( whole.pivot.rows.size(), t.pivot.rows.size(), "the table stays, with empty cells" );
      told( t, SavedAnalysis.TOTALS_MISSING );
    }
  }

  @Test
  void theReaderIsToldWhenTheTableCantBeLaidOut() throws Exception {
    JsonNode spec = named( "subtotals on an unfiltered" ).path( "spec" );
    TableData whole = new Plugin( null ).runSaved( spec, StudioParams.none(), TODAY );
    for ( boolean gone : new boolean[] { true, false } ) {
      int[] asked = new int[ 1 ];
      TableData t = new Plugin( null ) {
        @Override
        protected JsonNode describe( String catalog, String cube ) throws Exception {
          if ( asked[ 0 ]++ == 0 ) {
            return super.describe( catalog, cube ); // for the query
          }
          if ( gone ) {
            return null;
          }
          throw new IllegalStateException( "no description" );
        }
      }.runSaved( spec, StudioParams.none(), TODAY );
      assertNull( t.pivot );
      assertEquals( rows( whole ), rows( t ) );
      told( t, SavedAnalysis.PLAIN_ROWS );
    }
  }

  private static List<Integer> depths( JsonNode cube ) {
    List<Integer> out = new ArrayList<>();
    for ( JsonNode d : cube.path( "dimensions" ) ) {
      if ( "Markets".equals( d.path( "name" ).asText() ) ) {
        d.path( "hierarchies" ).get( 0 ).path( "levels" ).forEach( l -> out.add( l.path( "depth" ).asInt() ) );
      }
    }
    return out;
  }

  /** The levels a role leaves keep their depth, which filters compare and the table finds its labels by (CWBA-449). */
  @Test
  void aRoleThatHidesTheTopFiltersTheSame() throws Exception {
    JsonNode c = named( "a role that hides the All member, with filters" );
    String role = c.path( "role" ).asText();
    String cube = c.path( "spec" ).path( "cube" ).asText();
    JsonNode limited = new Plugin( role ).describe( "", cube );
    JsonNode open = new Plugin( null ).describe( "", cube );
    assertEquals( List.of( 1, 2 ), depths( limited ) );
    assertEquals( depths( open ), depths( limited ) );
    TableData t = new Plugin( role ).runSaved( c.path( "spec" ), StudioParams.none(), TODAY );
    assertNull( t.notice );
    List<String> labels = new ArrayList<>();
    t.pivot.rows.forEach( r -> labels.add( r.kind + " " + r.labels ) );
    assertEquals( List.of( "data [EMEA, France]", "data [EMEA, Spain]", "subtotal [EMEA total, ]", "total [Grand total, ]" ), labels );
  }

  /** Otherwise anOldFileShowsWhatTheScreenShows would prove nothing. */
  @Test
  void theirStoredQueriesGiveOtherRows() throws Exception {
    List<String> wrong = new ArrayList<>();
    for ( JsonNode c : golden.path( "cases" ) ) {
      if ( old.has( c.path( "name" ).asText() ) && c.path( "role" ).isMissingNode()
        && !screen( c.path( "results" ).get( 0 ) ).equals( rows( new Plugin( null ).toTable( file( c ), StudioParams.none(), TODAY ) ) ) ) {
        wrong.add( c.path( "name" ).asText() );
      }
    }
    assertTrue( wrong.size() >= 4, "wrong before: " + wrong );
  }

  private static JsonNode named( String name ) {
    for ( JsonNode c : golden.path( "cases" ) ) {
      if ( c.path( "name" ).asText().startsWith( name ) ) {
        return c;
      }
    }
    throw new AssertionError( name );
  }

  @Test
  void whatTheFileHoldsAsItsQueryIsNotRun() throws Exception {
    JsonNode c = named( "the top territory down" );
    ObjectNode tampered = file( c );
    tampered.putObject( "exec" ).put( "mdx", "SELECT {[Measures].[Cost]} ON COLUMNS, [Markets].[Country].Members ON ROWS FROM [Sales]" ).put( "filterText", "Nothing filtered" );
    TableData t = new Plugin( null ).runSaved( tampered, StudioParams.none(), TODAY );
    assertEquals( screen( c.path( "results" ).get( 0 ) ), rows( t ) );
    assertEquals( "Top 1 Territory by Amount", t.subtitle );
    // nor is one needed
    tampered.remove( "exec" );
    assertEquals( rows( t ), rows( new Plugin( null ).runSaved( tampered, StudioParams.none(), TODAY ) ) );
  }

  @Test
  void aFileThatCantBeBuiltRunsItsStoredQuery() throws Exception {
    JsonNode c = named( "the top territory down" );
    ObjectNode newer = file( c );
    newer.put( "version", 2 );
    ObjectNode unknown = file( c );
    ( (ObjectNode) unknown.path( "measures" ).get( 0 ) ).put( "base", "[Measures].[Salary]" );
    ObjectNode formula = file( c );
    formula.withArray( "measures" ).addObject().put( "id", "x" ).put( "kind", "calc" ).put( "caption", "x" ).put( "expression", "1, SOLVE_ORDER = 5" );
    List<List<Object>> stored = rows( new Plugin( null ).toTable( file( c ), StudioParams.none(), TODAY ) );
    for ( ObjectNode f : List.of( newer, unknown, formula ) ) {
      TableData t = new Plugin( null ).runSaved( f, StudioParams.none(), TODAY );
      assertEquals( stored, rows( t ) );
      assertEquals( file( c ).path( "exec" ).path( "filterText" ).asText(), t.subtitle );
      assertEquals( SavedAnalysis.MAY_DIFFER, t.notice, "its rows aren't the screen's" );
    }
    AnalysisExecutor noCube = new Plugin( null ) {
      @Override
      protected JsonNode describe( String catalog, String cube ) {
        throw new IllegalStateException( "no metadata" );
      }
    };
    assertEquals( stored, rows( noCube.runSaved( file( c ), StudioParams.none(), TODAY ) ) );
    assertNotEquals( stored, screen( c.path( "results" ).get( 0 ) ) );
  }

  /** CWBA-446: only a stored query whose rows can differ is worth a warning. */
  @Test
  void harmlessCasesSayNothing() throws Exception {
    JsonNode c = named( "the top territory down" );
    assertNull( new Plugin( null ).runSaved( file( c ), StudioParams.none(), TODAY ).notice, "built anew" );
    // saved by this version: the stored query is the one it would build
    ObjectNode current = file( c );
    current.set( "exec", SavedAnalysis.exec( current, new CubeModel( new Plugin( null ).describe( "", current.path( "cube" ).asText() ) ), TODAY ) );
    TableData t = new Plugin( null ).runSaved( current.put( "version", 2 ), StudioParams.none(), TODAY );
    assertNull( t.notice );
    assertEquals( screen( c.path( "results" ).get( 0 ) ), rows( t ) );
    // nothing in it depends on the order of filters
    ObjectNode plain = file( c );
    plain.putArray( "filters" );
    plain.put( "version", 2 );
    // a stored query from then has no subtotals, which would be worth a warning
    plain.path( "rows" ).forEach( l -> ( (ObjectNode) l ).remove( "showSubtotals" ) );
    assertNull( new Plugin( null ).runSaved( plain, StudioParams.none(), TODAY ).notice );
  }

  /** A saved analysis can't show the owner of a schedule what their role hides. */
  @Test
  void theOwnersRoleApplies() throws Exception {
    JsonNode c = named( "a role that hides" );
    assertTrue( rows( new Plugin( null ).runSaved( file( c ), StudioParams.none(), TODAY ) ).stream().anyMatch( r -> "Canada".equals( r.get( 0 ) ) ) );
    assertTrue( rows( new Plugin( c.path( "role" ).asText() ).runSaved( file( c ), StudioParams.none(), TODAY ) ).stream().noneMatch( r -> "Canada".equals( r.get( 0 ) ) ) );
  }
}
