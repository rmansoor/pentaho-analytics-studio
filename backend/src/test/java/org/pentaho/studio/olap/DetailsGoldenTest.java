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
import org.pentaho.studio.analysis.AnalysisExecutor;
import org.pentaho.studio.render.StudioParams;
import org.pentaho.studio.render.TableData;
import org.pentaho.studio.util.Json;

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
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CWBA-408: the rows of Show details, and the table of a server export, for what the viewer sees. details-golden.json
 * holds the reports, what the browser builds for them (checked by detailsGolden.test.ts) and the rows, worked out by
 * hand from the inserts below. Runs on the server's Mondrian over an in-memory database, with the cubes of
 * {@link TotalsGoldenTest}. {@code -Dupdate.golden=true} writes the looked-up members instead.
 */
class DetailsGoldenTest {
  private static final ObjectMapper JSON = new ObjectMapper().enable( SerializationFeature.INDENT_OUTPUT );
  private static final Path GOLDEN = Path.of( "src/test/resources/details-golden.json" );
  private static final boolean UPDATE = Boolean.getBoolean( "update.golden" );
  private static final String DB = "jdbc:hsqldb:mem:viewer";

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
          + "(4,1,2003,9,700,600),(4,2,2004,9,10,5),(4,3,2004,8,90,30),(5,1,2003,8,40,39),(5,1,2004,7,60,30)" } ) {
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
    mondrian = new URLClassLoader( urls.toArray( new URL[0] ), DetailsGoldenTest.class.getClassLoader() );
    Thread.currentThread().setContextClassLoader( mondrian );
    driver = (Driver) Class.forName( "mondrian.olap4j.MondrianOlap4jDriver", true, mondrian ).getDeclaredConstructor().newInstance();
  }

  @AfterAll
  static void stop() throws Exception {
    Thread.currentThread().setContextClassLoader( before );
    if ( db != null ) {
      db.close();
    }
    if ( mondrian != null ) {
      mondrian.close();
    }
  }

  // ------------------------------------------------------------------ details

  @TestFactory
  List<DynamicTest> detailsAreTheRowsBehindTheNumber() throws Exception {
    ObjectNode golden = (ObjectNode) JSON.readTree( Files.readString( GOLDEN ) );
    OlapResource olap = resource();
    List<DynamicTest> tests = new ArrayList<>();
    for ( JsonNode c : golden.path( "cases" ) ) {
      ArrayNode found = JSON.createArrayNode();
      for ( JsonNode q : c.path( "lookups" ) ) {
        // the members are what the browser reads
        ObjectNode members = JSON.createObjectNode();
        members.putArray( "columns" );
        members.set( "rows", run( olap, q.asText() ).path( "rows" ) );
        members.putArray( "cells" );
        found.add( members );
      }
      if ( UPDATE ) {
        ( (ObjectNode) c ).set( "found", found );
        continue;
      }
      tests.add( DynamicTest.dynamicTest( c.path( "name" ).asText(), () -> {
        assertEquals( c.path( "found" ), found );
        String mdx = c.path( "query" ).asText();
        JsonNode out = JSON.valueToTree( olap.drillThrough( body( mdx ).toString() ).getEntity() );
        out = out.isTextual() ? JSON.readTree( out.asText() ) : out;
        List<Double> rows = new ArrayList<>();
        out.path( "rows" ).forEach( r -> rows.add( r.path( r.size() - 1 ).asDouble() ) );
        rows.sort( null );
        List<Double> expected = new ArrayList<>();
        c.path( "rows" ).forEach( r -> expected.add( r.asDouble() ) );
        assertEquals( expected, rows, mdx + "\n" + out );
        double number = run( olap, mdx ).path( "cells" ).path( 0 ).path( 0 ).path( 0 ).asDouble();
        boolean distinct = mdx.contains( "[Measures].[Buyers]" );
        assertEquals( distinct ? expected.stream().distinct().count() : expected.stream().mapToDouble( x -> x ).sum(), number, 1e-9, mdx );
      } ) );
    }
    if ( UPDATE ) {
      Files.writeString( GOLDEN, JSON.writeValueAsString( golden ) + "\n" );
    }
    return tests;
  }

  // ------------------------------------------------------------------ exports

  @TestFactory
  List<DynamicTest> exportsFollowTheViewersChoices() throws Exception {
    List<DynamicTest> tests = new ArrayList<>();
    for ( JsonNode c : JSON.readTree( Files.readString( GOLDEN ) ).path( "exports" ) ) {
      tests.add( DynamicTest.dynamicTest( c.path( "name" ).asText(), () -> {
        TableData t = export( null, c.path( "request" ).path( "file" ), c.path( "request" ).path( "choices" ) );
        Map<String, Double> expected = new TreeMap<>();
        c.path( "table" ).fields().forEachRemaining( e -> expected.put( e.getKey(), e.getValue().asDouble() ) );
        assertEquals( expected, numbers( t ) );
        assertEquals( c.path( "subtitle" ).asText(), t.subtitle );
      } ) );
    }
    return tests;
  }

  @Test
  void aScheduledRunKeepsTheSavedChoices() throws Exception {
    assertEquals( Map.of( "France", 150.0, "Italy", 500.0, "Spain", 80.0, "Grand total", 730.0 ), numbers( executor( null ).toTable( saved(), StudioParams.none() ) ) );
  }

  @Test
  void onlyWhatThePromptsAllowIsAccepted() throws Exception {
    refused( "ask viewers", "{\"other\": [{\"u\": \"[Markets].[NA]\"}]}" );
    refused( "takes one value", "{\"terr\": [{\"u\": \"[Markets].[NA]\"}, {\"u\": \"[Markets].[EMEA]\"}]}" );
    for ( String u : List.of( "[Markets].[Nowhere]", "[Markets].[NA].[USA]", "[Markets].[All Marketss]", "[Markets]", "[Product].[Cars]", "", "NA",
      "[Markets].[NA]}, {[Markets].[EMEA]", "[Markets].[Territory].Members", "[Markets].[NA]/*@/p*/" ) ) {
      refused( "isn't available", JSON.createObjectNode().set( "terr", JSON.createArrayNode().add( JSON.createObjectNode().put( "u", u ) ) ).toString() );
    }
    refused( "can't be read", "{\"terr\": \"[Markets].[NA]\"}" );
    refused( "can't be read", "[]" );
    // the saved choice never stands in for All
    refused( "still filters", "{\"terr\": []}" );
  }

  @Test
  void aFilterTheAuthorDidntMarkCantBeChosen() throws Exception {
    ObjectNode file = saved();
    ( (ObjectNode) file.path( "filters" ).path( 0 ) ).remove( "prompt" );
    JsonNode choice = JSON.readTree( "{\"terr\": [{\"u\": \"[Markets].[NA]\"}]}" );
    assertThrows( Json.BadRequest.class, () -> export( null, file, choice ) );
  }

  @Test
  void aChoiceNeverShowsMoreThanTheRoleMay() throws Exception {
    JsonNode na = JSON.readTree( "{\"terr\": [{\"u\": \"[Markets].[NA]\"}]}" );
    assertEquals( Map.of( "Canada", 100.0, "USA", 700.0, "Grand total", 800.0 ), numbers( export( null, saved(), na ) ) );
    assertEquals( Map.of( "USA", 700.0, "Grand total", 700.0 ), numbers( export( "Limited", saved(), na ) ) );
    // a country the role can't see isn't there for it, also when the prompt asks for countries
    ObjectNode file = saved();
    for ( JsonNode n : List.of( file.path( "filters" ).path( 0 ), file.path( "exec" ).path( "params" ).path( 0 ) ) ) {
      ( (ObjectNode) n ).put( "level", "[Markets].[Country]" );
    }
    JsonNode canada = JSON.readTree( "{\"terr\": [{\"u\": \"[Markets].[NA].[Canada]\"}]}" );
    export( null, file, canada );
    assertThrows( Json.BadRequest.class, () -> export( "Limited", file, canada ) );
  }

  // ------------------------------------------------------------------ helpers

  private static void refused( String message, String choices ) throws Exception {
    JsonNode sent = JSON.readTree( choices );
    ObjectNode file = saved();
    Json.BadRequest e = assertThrows( Json.BadRequest.class, () -> export( null, file, sent ), choices );
    assertTrue( e.getMessage().contains( message ), choices + ": " + e.getMessage() );
  }

  /** The analysis as the first export case has it: Territory is EMEA, and its query. */
  private static ObjectNode saved() throws Exception {
    JsonNode file = JSON.readTree( Files.readString( GOLDEN ) ).path( "exports" ).path( 0 ).path( "request" ).path( "file" );
    assertFalse( file.isMissingNode(), "run the frontend test with UPDATE_GOLDEN=1 first" );
    return file.deepCopy();
  }

  private static TableData export( String role, JsonNode file, JsonNode choices ) throws Exception {
    return executor( role ).toTable( file, choices );
  }

  private static AnalysisExecutor executor( String role ) {
    return new AnalysisExecutor() {
      @Override
      protected OlapConnection connect( String catalog ) throws Exception {
        return DetailsGoldenTest.connect( role );
      }

      @Override
      protected JsonNode describe( String catalog, String cube ) throws Exception {
        return JSON.valueToTree( TotalsGoldenTest.resource( role ).describeCube( catalog, cube ) );
      }
    };
  }

  /** Country (or "Grand total") to amount. */
  private static Map<String, Double> numbers( TableData t ) {
    Map<String, Double> out = new TreeMap<>();
    assertTrue( t.numeric.contains( true ), () -> "no numbers: " + t.headers + " " + t.rows.stream().map( r -> r.cells ).toList() + " " + t.subtitle );
    t.rows.forEach( r -> out.put( r.kind == TableData.RowKind.TOTAL ? r.cells.get( 0 ) : r.cells.get( 1 ), (Double) r.raw.get( r.raw.size() - 1 ) ) );
    return out;
  }

  private static ObjectNode body( String mdx ) {
    return JSON.createObjectNode().put( "catalog", "Totals" ).put( "mdx", mdx );
  }

  private static JsonNode run( OlapResource olap, String mdx ) throws Exception {
    Map<String, Object> out = olap.runQuery( body( mdx ) );
    out.remove( "elapsedMs" );
    return JSON.readTree( JSON.writeValueAsString( out ) );
  }

  private static OlapConnection connect( String role ) throws Exception {
    String url = "jdbc:mondrian:Jdbc=" + DB + ";JdbcUser=sa;JdbcPassword=;Catalog=" + new File( "src/test/resources/totals-cube.xml" ).toURI() + ";"
      // a role gets a schema of its own: Mondrian's shared caches would let one test change another's result
      + ( role == null ? "" : "Role=" + role + ";UseSchemaPool=false;" );
    return driver.connect( url, new Properties() ).unwrap( OlapConnection.class );
  }

  private static OlapResource resource() {
    IOlapService service = (IOlapService) Proxy.newProxyInstance( DetailsGoldenTest.class.getClassLoader(), new Class<?>[] { IOlapService.class }, ( p, m, a ) -> {
      if ( !"getConnection".equals( m.getName() ) ) {
        throw new UnsupportedOperationException( m.getName() );
      }
      return connect( null );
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
}
