package com.crosswalkdata.helix.analytics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.Properties;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.olap4j.OlapConnection;
import jakarta.ws.rs.core.Response;
import org.pentaho.studio.mdx.CubeModel;
import org.pentaho.studio.mdx.SavedAnalysis;
import org.pentaho.studio.olap.OlapResource;
import org.pentaho.studio.olap.ServerJars;
import org.pentaho.studio.util.Json;

/**
 * CWBA-1226: four fields from one uploaded table on rows, with empty rows hidden. The cube is shaped as a dataset
 * publishes one CSV: every column its own shared dimension over the fact table. The full cross join is 72 million
 * combinations, over Mondrian's result limit; Mondrian must work out the rows that have data in SQL.
 */
class OneTableCrossJoinTest {

  private static final String URL = "jdbc:hsqldb:mem:onetable";
  private static final int ROWS = 1200;
  private static Connection db;
  private static ClassLoader before;
  private static int limitWas;
  private static File schema;

  @BeforeAll
  static void start() throws Exception {
    db = DriverManager.getConnection( URL, "sa", "" );
    try ( Statement s = db.createStatement() ) {
      s.execute( "create table CUSTOMERS (PHONE varchar(20), COUNTRY varchar(20), MANAGER varchar(20), DEPARTMENT varchar(20), "
        + "EMPLOYEES int, REVENUE double)" );
    }
    try ( PreparedStatement p = db.prepareStatement( "insert into CUSTOMERS values (?, ?, ?, ?, ?, ?)" ) ) {
      for ( int i = 0; i < ROWS; i++ ) {
        p.setString( 1, String.format( "555-%04d", i ) );
        p.setString( 2, "C" + ( i % 40 ) );
        p.setString( 3, "M" + ( i % 60 ) );
        p.setString( 4, "D" + ( i % 25 ) );
        p.setInt( 5, i );
        p.setDouble( 6, i * 10.0 );
        p.addBatch();
      }
      p.executeBatch();
    }
    StringBuilder x = new StringBuilder( "<Schema name=\"customers\">\n" );
    String[][] dims = { { "Phone Primary", "PHONE" }, { "Country", "COUNTRY" }, { "Account Manager", "MANAGER" },
      { "Department", "DEPARTMENT" } };
    for ( String[] d : dims ) {
      x.append( "  <Dimension name=\"" ).append( d[ 0 ] ).append( "\">\n    <Hierarchy hasAll=\"true\">\n"
        + "      <Table name=\"CUSTOMERS\"/>\n      <Level name=\"" ).append( d[ 0 ] )
        .append( "\" uniqueMembers=\"false\" column=\"" ).append( d[ 1 ] ).append( "\" type=\"String\">\n      </Level>\n"
          + "    </Hierarchy>\n  </Dimension>\n" );
    }
    x.append( "  <Cube name=\"customers\">\n    <Table name=\"CUSTOMERS\"/>\n" );
    for ( String[] d : dims ) {
      x.append( "    <DimensionUsage name=\"" ).append( d[ 0 ] ).append( "\" source=\"" ).append( d[ 0 ] ).append( "\"/>\n" );
    }
    x.append( "    <Measure name=\"Number of Employees\" column=\"EMPLOYEES\" aggregator=\"sum\"/>\n"
      + "    <Measure name=\"Annual Revenue\" column=\"REVENUE\" aggregator=\"sum\"/>\n  </Cube>\n</Schema>\n" );
    schema = Files.createTempFile( "one-table", ".mondrian.xml" ).toFile();
    schema.deleteOnExit();
    Files.writeString( schema.toPath(), x );
    before = ServerJars.enter();
    limitWas = ServerJars.setMondrianNumber( "ResultLimit", 5_000_000 );
  }

  @AfterAll
  static void stop() throws Exception {
    ServerJars.setMondrianNumber( "ResultLimit", limitWas );
    ServerJars.leave( before );
    try ( Statement s = db.createStatement() ) {
      s.execute( "drop table CUSTOMERS" );
    }
    db.close();
  }

  static OlapConnection connect() throws Exception {
    String url = "jdbc:mondrian:Jdbc=" + URL + ";JdbcUser=sa;JdbcPassword=;Catalog=" + schema.toURI() + ";";
    return ServerJars.driver().connect( url, new Properties() ).unwrap( OlapConnection.class );
  }

  static final String[] LEVELS = { "[Phone Primary].[Phone Primary]", "[Country].[Country]",
    "[Account Manager].[Account Manager]", "[Department].[Department]" };

  static JsonNode spec() throws Exception {
    StringBuilder rows = new StringBuilder();
    for ( String l : LEVELS ) {
      String h = l.substring( 0, l.indexOf( "]." ) + 1 );
      rows.append( rows.length() == 0 ? "" : "," ).append( "{\"level\":\"" ).append( l ).append( "\",\"hierarchy\":\"" )
        .append( h ).append( "\",\"caption\":\"x\"}" );
    }
    return Json.parse( "{\"version\":1,\"kind\":\"analysis\",\"title\":\"t\",\"catalog\":\"customers\",\"cube\":\"customers\","
      + "\"rows\":[" + rows + "],\"columns\":[],\"measures\":["
      + "{\"id\":\"e\",\"kind\":\"base\",\"base\":\"[Measures].[Number of Employees]\",\"caption\":\"Employees\"},"
      + "{\"id\":\"r\",\"kind\":\"base\",\"base\":\"[Measures].[Annual Revenue]\",\"caption\":\"Revenue\"}],"
      + "\"filters\":[],\"view\":\"table\",\"options\":{\"showEmpty\":false}}" );
  }

  /** Analytics Studio's olap endpoints on the test cube. */
  static OlapResource resource() {
    return new OlapResource() {
      @Override
      public OlapConnection connect( String catalog ) throws Exception {
        return OneTableCrossJoinTest.connect();
      }
    };
  }

  static String query( String mdx, int status ) throws Exception {
    Response r = resource().query( "{\"catalog\":\"customers\",\"mdx\":" + Json.MAPPER.writeValueAsString( mdx ) + "}" );
    assertEquals( status, r.getStatus(), String.valueOf( r.getEntity() ) );
    return String.valueOf( r.getEntity() );
  }

  @Test
  void fourFieldsOfOneTableComeBackWithOnlyTheirRowsThatHaveData() throws Exception {
    Response cube = resource().cube( "customers", "customers" );
    assertEquals( 200, cube.getStatus(), String.valueOf( cube.getEntity() ) );
    String mdx = SavedAnalysis.exec( spec(), new CubeModel( Json.parse( String.valueOf( cube.getEntity() ) ) ),
      LocalDate.of( 2026, 12, 28 ) ).path( "mdx" ).asText();
    assertTrue( mdx.contains( "NON EMPTY" ) && !mdx.contains( "Hierarchize" ), mdx );
    JsonNode answer = Json.parse( query( mdx, 200 ) );
    assertEquals( ROWS, answer.path( "rows" ).size(), answer.toString().substring( 0, 300 ) );
  }

  @Test
  void eachFieldWrappedInHierarchizeHitsTheLimitAndThePageGetsASentence() throws Exception {
    String set = "";
    for ( String l : LEVELS ) {
      String one = "Hierarchize(" + l + ".Members)";
      set = set.isEmpty() ? one : "CrossJoin(" + set + ", " + one + ")";
    }
    JsonNode answer = Json.parse( query( "SELECT NON EMPTY {[Measures].[Number of Employees]} ON COLUMNS, NON EMPTY "
      + set + " ON ROWS FROM [customers]", QueryLimits.STATUS ) );
    assertEquals( QueryLimits.CODE, answer.path( "code" ).asText() );
    assertTrue( answer.path( "size" ).asLong() > 5_000_000L, answer.toString() );
    assertTrue( answer.path( "error" ).asText().startsWith( "This view combines too many values (about " ), answer.toString() );
    assertFalse( answer.toString().contains( "Mondrian" ), answer.toString() );
  }
}
