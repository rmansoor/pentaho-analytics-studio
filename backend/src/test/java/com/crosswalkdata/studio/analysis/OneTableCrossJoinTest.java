/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.analysis;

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
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.pentaho.studio.mdx.MdxBuilder;
import org.olap4j.OlapConnection;
import jakarta.ws.rs.core.Response;
import org.pentaho.studio.mdx.CubeModel;
import org.pentaho.studio.mdx.SavedAnalysis;
import com.crosswalkdata.studio.olap.OlapResource;
import com.crosswalkdata.studio.olap.ServerJars;
import org.pentaho.studio.util.Json;

/**
 * CWBA-1226: four fields from one uploaded table on rows, with empty rows hidden. The cube is shaped as a dataset
 * publishes one CSV: every column its own shared dimension over the fact table, but for Country, which has a Region
 * above it. The full cross join is 72 million combinations, over Mondrian's result limit; Mondrian must work out the
 * rows that have data in SQL, also when a field is filtered.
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
      s.execute( "create table CUSTOMERS (PHONE varchar(20), REGION varchar(20), COUNTRY varchar(20), MANAGER varchar(20), "
        + "DEPARTMENT varchar(20), EMPLOYEES int, REVENUE double)" );
    }
    try ( PreparedStatement p = db.prepareStatement( "insert into CUSTOMERS values (?, ?, ?, ?, ?, ?, ?)" ) ) {
      for ( int i = 0; i < ROWS; i++ ) {
        p.setString( 1, String.format( "555-%04d", i ) );
        p.setString( 2, "R" + ( i % 40 % 4 ) );
        p.setString( 3, "C" + ( i % 40 ) );
        p.setString( 4, "M" + ( i % 60 ) );
        p.setString( 5, "D" + ( i % 25 ) );
        p.setInt( 6, i );
        p.setDouble( 7, i * 10.0 );
        p.addBatch();
      }
      p.executeBatch();
    }
    StringBuilder x = new StringBuilder( "<Schema name=\"customers\">\n" );
    String[][] dims = { { "Phone Primary", "PHONE" }, { "Country", "COUNTRY" }, { "Account Manager", "MANAGER" },
      { "Department", "DEPARTMENT" } };
    for ( String[] d : dims ) {
      x.append( "  <Dimension name=\"" ).append( d[ 0 ] ).append( "\">\n    <Hierarchy hasAll=\"true\">\n"
        + "      <Table name=\"CUSTOMERS\"/>\n" ).append( "COUNTRY".equals( d[ 1 ] )
          ? "      <Level name=\"Region\" uniqueMembers=\"true\" column=\"REGION\" type=\"String\"/>\n" : "" )
        .append( "      <Level name=\"" ).append( d[ 0 ] )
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
    return spec( new String[ LEVELS.length ] );
  }

  /** The four fields on rows, each sorted by name as given (null: in the cube's order). */
  static JsonNode spec( String[] sorts ) throws Exception {
    return spec( sorts, "" );
  }

  /** The four fields on rows, each sorted by name as given (null: in the cube's order), with these filters. */
  static JsonNode spec( String[] sorts, String filters ) throws Exception {
    StringBuilder rows = new StringBuilder();
    for ( int i = 0; i < LEVELS.length; i++ ) {
      String l = LEVELS[ i ];
      String h = l.substring( 0, l.indexOf( "]." ) + 1 );
      rows.append( rows.length() == 0 ? "" : "," ).append( "{\"level\":\"" ).append( l ).append( "\",\"hierarchy\":\"" )
        .append( h ).append( "\",\"caption\":\"x\"" ).append( sorts[ i ] == null ? "" : ",\"sort\":\"" + sorts[ i ] + "\"" )
        .append( "}" );
    }
    return Json.parse( "{\"version\":1,\"kind\":\"analysis\",\"title\":\"t\",\"catalog\":\"customers\",\"cube\":\"customers\","
      + "\"rows\":[" + rows + "],\"columns\":[],\"measures\":["
      + "{\"id\":\"e\",\"kind\":\"base\",\"base\":\"[Measures].[Number of Employees]\",\"caption\":\"Employees\"},"
      + "{\"id\":\"r\",\"kind\":\"base\",\"base\":\"[Measures].[Annual Revenue]\",\"caption\":\"Revenue\"}],"
      + "\"filters\":[" + filters + "],\"view\":\"table\",\"options\":{\"showEmpty\":false}}" );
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

  /** A members filter on Country at {@code level} keeping these members. */
  static String countries( String level, String... members ) {
    StringBuilder m = new StringBuilder();
    for ( String u : members ) {
      m.append( m.length() == 0 ? "" : "," ).append( "{\"u\":\"" ).append( u ).append( "\",\"c\":\"x\"}" );
    }
    return "{\"id\":\"f\",\"kind\":\"members\",\"mode\":\"include\",\"level\":\"" + level
      + "\",\"hierarchy\":\"[Country]\",\"caption\":\"x\",\"members\":[" + m + "]}";
  }

  /**
   * The rows of this spec, from the MDX the page makes for it as it is edited. A saved run's MDX keeps member filters
   * as parameters for the run's values, which can be members of any level: those keep their Intersect.
   */
  static JsonNode run( JsonNode spec, String... expected ) throws Exception {
    Response cube = resource().cube( "customers", "customers" );
    assertEquals( 200, cube.getStatus(), String.valueOf( cube.getEntity() ) );
    CubeModel model = new CubeModel( Json.parse( String.valueOf( cube.getEntity() ) ) );
    String mdx = MdxBuilder.build( spec, "customers", l -> model.levels.containsKey( l ) ? model.levels.get( l ).depth : 0,
      LocalDate.of( 2026, 12, 28 ), model, Json.MAPPER.createArrayNode() );
    for ( String e : expected ) {
      assertTrue( mdx.contains( e ), mdx );
    }
    return Json.parse( query( mdx, 200 ) ).path( "rows" );
  }

  /** The countries of these rows, in their order, each once. */
  static List<String> countriesOf( JsonNode rows ) {
    Set<String> out = new LinkedHashSet<>();
    rows.forEach( r -> out.add( r.path( 1 ).path( "c" ).asText() ) );
    return new ArrayList<>( out );
  }

  @Test
  void countriesPickedFromTheShownLevelStillComeFromSql() throws Exception {
    // picked out of order: the rows still come in the cube's order
    JsonNode rows = run( spec( new String[ LEVELS.length ], countries( "[Country].[Country]", "[Country].[R1].[C5]",
      "[Country].[R1].[C1]" ) ), "NON EMPTY Hierarchize(CrossJoin(CrossJoin(CrossJoin([Phone Primary].[Phone Primary].Members, "
        + "{[Country].[R1].[C5], [Country].[R1].[C1]}), " );
    assertEquals( 2 * ROWS / 40, rows.size() );
    assertEquals( List.of( "C1", "C5" ), countriesOf( rows ) );
    List<String> phones = new ArrayList<>();
    rows.forEach( r -> phones.add( r.path( 0 ).path( "c" ).asText() ) );
    assertEquals( phones.stream().sorted().toList(), phones );
  }

  @Test
  void theCountriesOfOneRegionStillComeFromSql() throws Exception {
    JsonNode rows = run( spec( new String[ LEVELS.length ], countries( "[Country].[Region]", "[Country].[R1]" ) ),
      "Descendants([Country].[R1], [Country].[Country])" );
    assertEquals( 10 * ROWS / 40, rows.size() );
    List<String> each = countriesOf( rows );
    assertEquals( 10, each.size(), each.toString() );
    each.forEach( c -> assertEquals( 1, Integer.parseInt( c.substring( 1 ) ) % 4, each.toString() ) );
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

  /** The phones of the answer's rows, in order. */
  static java.util.List<String> phones( JsonNode answer ) {
    java.util.List<String> out = new java.util.ArrayList<>();
    answer.path( "rows" ).forEach( r -> out.add( r.path( 0 ).path( "c" ).asText() ) );
    return out;
  }

  // CWBA-1227: a field sorted by name no longer keeps Mondrian from working out the rows in SQL
  @Test
  void aNearlyUniqueFieldSortedByNameStillComesBackInSql() throws Exception {
    String[] sorts = { "DESC", null, null, "ASC" };
    String mdx = SavedAnalysis.exec( spec( sorts ), new CubeModel( Json.parse( String.valueOf( resource().cube( "customers",
      "customers" ).getEntity() ) ) ), LocalDate.of( 2026, 12, 28 ) ).path( "mdx" ).asText();
    assertTrue( mdx.contains( "Order(CrossJoin(" ), mdx );
    java.util.List<String> got = phones( Json.parse( query( mdx, 200 ) ) );
    assertEquals( ROWS, got.size() );
    java.util.List<String> want = new java.util.ArrayList<>( got );
    want.sort( java.util.Comparator.reverseOrder() );
    assertEquals( want, got, "phones by name, descending" );

    // the same order as each field sorted on its own, which Mondrian could only work out in memory
    String perField = "CrossJoin(CrossJoin(CrossJoin(Order(" + LEVELS[ 0 ] + ".Members, [Phone Primary].CurrentMember.Caption, DESC), "
      + LEVELS[ 1 ] + ".Members), " + LEVELS[ 2 ] + ".Members), Order(" + LEVELS[ 3 ] + ".Members, [Department].CurrentMember"
      + ".Caption, ASC))";
    JsonNode limit = Json.parse( query( "SELECT NON EMPTY {[Measures].[Number of Employees]} ON COLUMNS, NON EMPTY " + perField
      + " ON ROWS FROM [customers]", QueryLimits.STATUS ) );
    assertEquals( QueryLimits.CODE, limit.path( "code" ).asText() );
  }

  @Test
  void anUnsortedFieldBeforeASortedOneKeepsTheCubesOrder() throws Exception {
    String mdx = SavedAnalysis.exec( spec( new String[] { null, null, null, "DESC" } ), new CubeModel( Json.parse( String.valueOf(
      resource().cube( "customers", "customers" ).getEntity() ) ) ), LocalDate.of( 2026, 12, 28 ) ).path( "mdx" ).asText();
    assertTrue( mdx.contains( "Rank([Phone Primary].CurrentMember" ), mdx );
    java.util.List<String> got = phones( Json.parse( query( mdx, 200 ) ) );
    java.util.List<String> want = new java.util.ArrayList<>( got );
    want.sort( null );
    assertEquals( ROWS, got.size() );
    assertEquals( want, got, "phones in the cube's order" );
  }
}
