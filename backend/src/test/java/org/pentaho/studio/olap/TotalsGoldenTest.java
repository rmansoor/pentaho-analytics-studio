package org.pentaho.studio.olap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.olap4j.OlapConnection;
import org.pentaho.platform.api.engine.IPentahoSession;
import org.pentaho.platform.plugin.action.olap.IOlapService;

import java.io.File;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CWBA-406: subtotals, grand totals and column totals are the cube's own values. totals-golden.json holds reports, the
 * queries the browser builds for them, Mondrian's answers, and the truth: each total's members, named by hand, read
 * with a plain WHERE. This test runs all of it on the server's Mondrian over an in-memory database, through
 * {@link OlapResource}; totalsGolden.test.ts checks that the browser builds those queries and that the pivot it lays out
 * shows the truth. {@code -Dupdate.golden=true} writes the answers instead.
 */
class TotalsGoldenTest {
  private static final ObjectMapper JSON = new ObjectMapper().enable( SerializationFeature.INDENT_OUTPUT );
  private static final Path GOLDEN = Path.of( "src/test/resources/totals-golden.json" );
  private static final boolean UPDATE = Boolean.getBoolean( "update.golden" );
  private static final String DB = "jdbc:hsqldb:mem:totals";
  private static final List<String> TRUTH = List.of( "Amount", "Average", "Buyers", "Margin" );

  private static Connection db;
  private static URLClassLoader mondrian;
  private static ClassLoader before;
  private static Driver driver;

  @BeforeAll
  static void start() throws Exception {
    db = DriverManager.getConnection( DB, "sa", "" );
    try ( Statement s = db.createStatement() ) {
      for ( String sql : new String[] { "create table M (MID int, T varchar(20), C varchar(20))", "create table P (PID int, L varchar(20))", "create table Y (Y int)",
        "create table MONTHS (TID int, YY int, MM int)", "create table FM (MID int, TID int, CUST int, AMT double, COST double)",
        "insert into MONTHS values (1,2003,1),(2,2003,2),(3,2004,1),(4,2004,2)",
        "insert into FM values (1,1,1,100,60),(1,2,1,1000,10),(1,3,2,300,150),(2,1,1,80,70),(2,4,3,2000,10),(4,1,9,700,600),(4,3,9,10,5),(4,4,8,4000,30)",
        "create table F (MID int, PID int, Y int, CUST int, AMT double, COST double)",
        "insert into M values (1,'EMEA','France'),(2,'EMEA','Spain'),(3,'EMEA','Italy'),(4,'NA','USA'),(5,'NA','Canada')",
        "insert into P values (1,'Cars'),(2,'Planes'),(3,'Ships')", "insert into Y values (2003),(2004)",
        // buyers repeat across countries, lines and years, so their counts never add up
        "insert into F values (1,1,2003,1,100,60),(1,1,2003,2,50,40),(1,2,2004,1,300,150),(2,1,2003,1,80,70),(2,3,2004,3,20,10),(3,1,2004,2,500,100),"
          + "(4,1,2003,9,700,600),(4,2,2004,9,10,5),(4,3,2004,8,90,30),(5,1,2003,8,40,39),(5,1,2004,7,60,30)",
        // sales without an amount or a cost: an average and its count leave them out, so sum / count is the average only where
        // the count counts amounts, not rows (CWBA-416). They change no other measure.
        "insert into F values (1,2,2004,1,null,null),(4,1,2003,9,null,null),(2,1,2003,1,null,null)" } ) {
        s.execute( sql );
      }
    }
    // the server's own Mondrian and its libraries; the olap4j API stays the test's
    File[] jars = new File( System.getProperty( "pentaho.lib" ) ).listFiles( f -> f.getName().endsWith( ".jar" ) );
    assertTrue( jars != null && jars.length > 0, "no jars in pentaho.lib" );
    List<URL> urls = new ArrayList<>();
    for ( File j : jars ) {
      urls.add( j.toURI().toURL() );
    }
    before = Thread.currentThread().getContextClassLoader();
    mondrian = new URLClassLoader( urls.toArray( new URL[0] ), TotalsGoldenTest.class.getClassLoader() );
    Thread.currentThread().setContextClassLoader( mondrian );
    driver = (Driver) Class.forName( "mondrian.olap4j.MondrianOlap4jDriver", true, mondrian ).getDeclaredConstructor().newInstance();
  }

  @AfterAll
  static void stop() throws Exception {
    Thread.currentThread().setContextClassLoader( before );
    if ( db != null ) {
      // another test may make its own database by this name
      try ( Statement st = db.createStatement() ) {
        st.execute( "SHUTDOWN" );
      }
      db.close();
    }
    if ( mondrian != null ) {
      mondrian.close();
    }
  }

  /** The endpoint, with its platform service replaced by this cube. */
  static OlapResource resource( String role ) {
    return resource( role, false );
  }

  /** @param fresh a schema of its own, which has cached nothing */
  private static OlapResource resource( String role, boolean fresh ) {
    IOlapService service = (IOlapService) Proxy.newProxyInstance( TotalsGoldenTest.class.getClassLoader(), new Class<?>[] { IOlapService.class }, ( p, m, a ) -> {
      if ( !"getConnection".equals( m.getName() ) ) {
        throw new UnsupportedOperationException( m.getName() );
      }
      return fresh ? connect( role, ";UseSchemaPool=false;" ) : connect( role );
    } );
    return new OlapResource() {
      @Override
      protected IOlapService olap() {
        return service;
      }

      @Override
      protected IPentahoSession session() {
        return null;
      }
    };
  }

  @TestFactory
  List<DynamicTest> everyTotalIsTheCubesOwn() throws Exception {
    ObjectNode golden = (ObjectNode) JSON.readTree( Files.readString( GOLDEN ) );
    List<DynamicTest> tests = new ArrayList<>();
    for ( String cube : List.of( "Sales", "Calendar sales", "Yearly sales", "Monthly sales" ) ) {
      JsonNode meta = JSON.valueToTree( resource( null ).describeCube( "Totals", cube ) );
      if ( UPDATE ) {
        ( (ObjectNode) golden.path( "meta" ) ).set( cube, meta );
      }
      tests.add( DynamicTest.dynamicTest( cube + " is described as the browser was told", () -> assertEquals( golden.path( "meta" ).path( cube ), meta ) ) );
    }
    for ( JsonNode c : golden.path( "cases" ) ) {
      OlapResource olap = resource( c.path( "role" ).isTextual() ? c.path( "role" ).asText() : null );
      ArrayNode results = JSON.createArrayNode();
      for ( JsonNode q : c.path( "queries" ) ) {
        results.add( run( olap, q.asText() ) );
      }
      ObjectNode truth = truth( olap, c );
      if ( UPDATE ) {
        ( (ObjectNode) c ).set( "results", results );
        ( (ObjectNode) c ).set( "truth", truth );
      }
      tests.add( DynamicTest.dynamicTest( c.path( "name" ).asText(), () -> {
        assertFalse( c.path( "queries" ).isEmpty(), "run the frontend test with UPDATE_GOLDEN=1 first" );
        assertEquals( c.path( "truth" ), truth );
        assertEquals( c.path( "results" ), results );
      } ) );
    }
    if ( UPDATE ) {
      Files.writeString( GOLDEN, JSON.writeValueAsString( golden ) + "\n" );
    }
    return tests;
  }

  /**
   * CWBA-416, CWBA-520: Mondrian can't total an average over more members than mondrian.rolap.maxConstraints (1,000 by
   * default) and leaves the cell blank. Worked out from its sum and count it can. Here the limit is 2, and the grand
   * total of three countries is the same as without a limit. Distinct counts still can't be totalled; they show a message.
   */
  @Test
  void anAverageIsTotalledOverMoreMembersThanMondrianLists() throws Exception {
    JsonNode c = null;
    for ( JsonNode x : JSON.readTree( Files.readString( GOLDEN ) ).path( "cases" ) ) {
      c = x.path( "name" ).asText().startsWith( "a filter below the subtotal" ) ? x : c;
    }
    assertTrue( c != null && c.path( "rows" ).path( "Grand total" ).asText().split( "," ).length == 3, "the case totals three countries" );
    Object limit = Class.forName( "mondrian.olap.MondrianProperties", true, mondrian ).getMethod( "instance" ).invoke( null );
    Object maxConstraints = limit.getClass().getField( "MaxConstraints" ).get( limit );
    java.lang.reflect.Method set = maxConstraints.getClass().getMethod( "set", int.class );
    int before = ( (Number) maxConstraints.getClass().getMethod( "get" ).invoke( maxConstraints ) ).intValue();
    set.invoke( maxConstraints, 2 );
    try {
      OlapResource olap = resource( null, true );
      int averages = 0;
      int blank = 0;
      for ( int q = 0; q < c.path( "queries" ).size(); q++ ) {
        String mdx = c.path( "queries" ).path( q ).asText();
        JsonNode got = run( olap, mdx );
        // the same question with Mondrian's own average, to show what the limit does to it
        int select = mdx.indexOf( "SELECT" );
        JsonNode own = run( olap, mdx.substring( 0, select ) + mdx.substring( select ).replace( "[__avg__Average]", "[Average]" ) );
        JsonNode want = c.path( "results" ).path( q );
        assertEquals( want.path( "columns" ), got.path( "columns" ) );
        assertEquals( want.path( "rows" ), got.path( "rows" ) );
        for ( int col = 0; col < want.path( "columns" ).size(); col++ ) {
          JsonNode tuple = want.path( "columns" ).path( col );
          String measure = tuple.path( tuple.size() - 1 ).path( "u" ).asText();
          if ( measure.contains( "Buyers" ) ) {
            continue;
          }
          for ( int row = 0; row < want.path( "cells" ).size(); row++ ) {
            assertEquals( want.path( "cells" ).path( row ).path( col ).path( 0 ), got.path( "cells" ).path( row ).path( col ).path( 0 ), q + ": " + measure + " row " + row );
            blank += measure.contains( "__avg__Average" ) && got.path( "cells" ).path( row ).path( col ).path( 0 ).isNumber()
              && own.path( "cells" ).path( row ).path( col ).path( 0 ).isNull() ? 1 : 0;
            averages += measure.contains( "__avg__Average" ) && got.path( "cells" ).path( row ).path( col ).path( 0 ).isNumber() ? 1 : 0;
          }
        }
      }
      assertTrue( averages > 0, "averages were asked for as sum / count" );
      assertTrue( blank > 0, "Mondrian's own average is blank over more members than the limit" );
    } finally {
      set.invoke( maxConstraints, before );
    }
  }

  /** A distinct count of the column counts equal amounts once: sum / distinct count would be a wrong average. */
  @Test
  void aDistinctCountIsNoCountForAnAverage() throws Exception {
    for ( String cube : new String[] { "Sales", "Yearly sales" } ) {
      JsonNode average = null;
      for ( JsonNode m : JSON.valueToTree( resource( null, true ).describeCube( "Totals", cube ) ).path( "measures" ) ) {
        average = "[Measures].[Average]".equals( m.path( "uniqueName" ).asText() ) ? m : average;
      }
      assertTrue( average != null, cube + " has the average" );
      assertEquals( "Sales".equals( cube ), average.has( "averageOf" ), cube + ": " + average );
    }
  }

  /** A role that may not use the sum and the count gets Mondrian's own average: a query naming them would fail. */
  @Test
  void aRoleWithoutTheSumAndCountKeepsTheAverage() throws Exception {
    for ( boolean all : new boolean[] { true, false } ) {
      JsonNode average = null;
      for ( JsonNode m : JSON.valueToTree( resource( all ? "Limited" : "AverageOnly", true ).describeCube( "Totals", "Sales" ) ).path( "measures" ) ) {
        average = "[Measures].[Average]".equals( m.path( "uniqueName" ).asText() ) ? m : average;
      }
      assertTrue( average != null, "the role sees the average" );
      assertEquals( all, average.has( "averageOf" ), String.valueOf( average ) );
    }
  }

  static OlapConnection connect( String role ) throws Exception {
    return connect( role, "" );
  }

  private static OlapConnection connect( String role, String more ) throws Exception {
    String url = "jdbc:mondrian:Jdbc=" + DB + ";JdbcUser=sa;JdbcPassword=;Catalog=" + new File( "src/test/resources/totals-cube.xml" ).toURI() + ";"
      + ( role == null ? "" : "Role=" + role + ";" ) + more;
    return driver.connect( url, new Properties() ).unwrap( OlapConnection.class );
  }

  private static JsonNode run( OlapResource olap, String mdx ) throws Exception {
    Map<String, Object> out = olap.runQuery( JSON.createObjectNode().put( "catalog", "Totals" ).put( "mdx", mdx ) );
    out.remove( "elapsedMs" );
    return JSON.readTree( JSON.writeValueAsString( out ) );
  }

  /** "row|column|measure" to the cube's value for the members the case names. */
  private static ObjectNode truth( OlapResource olap, JsonNode c ) throws Exception {
    ObjectNode out = JSON.createObjectNode();
    StringBuilder measures = new StringBuilder();
    TRUTH.forEach( m -> measures.append( measures.length() == 0 ? "" : ", " ).append( "[Measures].[" ).append( m ).append( ']' ) );
    for ( Iterator<Map.Entry<String, JsonNode>> rows = c.path( "rows" ).fields(); rows.hasNext(); ) {
      Map.Entry<String, JsonNode> row = rows.next();
      for ( Iterator<Map.Entry<String, JsonNode>> cols = c.path( "cols" ).fields(); cols.hasNext(); ) {
        Map.Entry<String, JsonNode> col = cols.next();
        String where = col.getValue().asText().isEmpty() ? row.getValue().asText() : "CrossJoin(" + row.getValue().asText() + ", " + col.getValue().asText() + ")";
        JsonNode cells = run( olap, "SELECT {" + measures + "} ON COLUMNS FROM [" + c.path( "spec" ).path( "cube" ).asText() + "] WHERE " + where ).path( "cells" ).path( 0 );
        for ( int i = 0; i < TRUTH.size(); i++ ) {
          out.set( row.getKey() + "|" + col.getKey() + "|" + TRUTH.get( i ), cells.path( i ).path( 0 ) );
        }
      }
    }
    return out;
  }
}
