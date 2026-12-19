package org.pentaho.studio.olap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.olap4j.CellSet;
import org.olap4j.OlapConnection;
import org.olap4j.metadata.Hierarchy;
import org.olap4j.metadata.Member;
import org.pentaho.platform.api.engine.IPentahoSession;
import org.pentaho.platform.plugin.action.olap.IOlapService;

import java.io.File;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The rows Show details lists, per role, through the endpoint and the server's Mondrian over an in-memory database.
 * The cube's first year is 2003, and a query that doesn't name a year reads that one. 2003 has: France 100 (Ann),
 * Spain 80 (Cid), USA 700 (Bob) and Canada 40 (Dan), all Cars.
 */
class DetailRowsTest {
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final String DB = "jdbc:hsqldb:mem:details";
  private static final String AMOUNT = "SELECT {[Measures].[Amount]} ON COLUMNS FROM [Sales]";

  private static Connection db;
  private static URLClassLoader mondrian;
  private static ClassLoader before;
  private static Driver driver;

  @BeforeAll
  static void start() throws Exception {
    db = DriverManager.getConnection( DB, "sa", "" );
    try ( Statement s = db.createStatement() ) {
      for ( String sql : new String[] { "create table M (MID int, T varchar(20), C varchar(20))", "create table P (PID int, L varchar(20))",
        "create table Y (Y int)", "create table E (EID int, BOSS int, N varchar(20))", "create table EC (EID int, BOSS int)",
        "create table G (MID int, L varchar(20), S varchar(20), C varchar(20))", "create table F (MID int, PID int, Y int, EID int, AMT double)",
        "insert into M values (1,'EMEA','France'),(2,'EMEA','Spain'),(3,'EMEA','Italy'),(4,'NA','USA'),(5,'NA','Canada')",
        "insert into P values (1,'Cars'),(2,'Planes')", "insert into Y values (2003),(2004)",
        "insert into E values (1,0,'Ann'),(2,1,'Bob'),(3,1,'Cid'),(4,2,'Dan')",
        "insert into EC values (1,1),(2,2),(3,3),(4,4),(2,1),(3,1),(4,1),(4,2)",
        "insert into G values (1,'US','CA','LA'),(2,'US','CA','SF'),(3,'US','WA','Seattle'),(4,'Vatican','','Vatican'),(5,'Israel','','Haifa')",
        "insert into F values (1,1,2003,1,100),(1,2,2004,2,300),(2,1,2003,3,80),(3,1,2004,4,500),(4,1,2003,2,700),(4,2,2004,3,10),(5,1,2003,4,40),(5,1,2004,1,60)" } ) {
        s.execute( sql );
      }
    }
    File[] jars = new File( System.getProperty( "pentaho.lib" ) ).listFiles( f -> f.getName().endsWith( ".jar" ) );
    assertTrue( jars != null && jars.length > 0, "no jars in pentaho.lib" );
    List<URL> urls = new ArrayList<>();
    for ( File j : jars ) {
      urls.add( j.toURI().toURL() );
    }
    before = Thread.currentThread().getContextClassLoader();
    mondrian = new URLClassLoader( urls.toArray( new URL[0] ), DetailRowsTest.class.getClassLoader() );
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

  // ------------------------------------------------------------------ the member the role sees partly

  @Test
  void aMemberSeenPartlyListsOnlyTheVisibleRows() throws Exception {
    for ( String mdx : List.of( AMOUNT + " WHERE ([Markets].[NA])", AMOUNT + " WHERE {[Markets].[NA]}", AMOUNT + " WHERE CrossJoin({[Product].[Cars]}, {[Markets].[NA]})",
      "SELECT {[Measures].[Amount]} ON COLUMNS, {[Markets].[NA]} ON ROWS FROM [Sales]",
      "SELECT CrossJoin({[Markets].[NA]}, {[Measures].[Amount]}) ON COLUMNS FROM [Sales]",
      "SELECT {[Markets].[NA]} ON COLUMNS FROM [Sales] WHERE ([Measures].[Amount])" ) ) {
      assertRows( "Partial", mdx, null, 700 );
    }
  }

  @Test
  void aHierarchyTheCellDoesntNameIsLimitedToo() throws Exception {
    assertRows( "Partial", AMOUNT, null, 80, 100, 700 );
    assertRows( "Partial", AMOUNT + " WHERE ([Product].[Cars])", null, 80, 100, 700 );
    assertRows( "Partial", AMOUNT + " WHERE ([Markets].[All Marketss])", null, 80, 100, 700 );
    assertRows( "Except", AMOUNT, null, 100 );
    assertRows( "Except", AMOUNT + " WHERE ([Markets].[EMEA])", null, 100 );
  }

  @Test
  void filtersDontBringHiddenRowsBack() throws Exception {
    assertRows( "Partial", AMOUNT + " WHERE {[Markets].[EMEA], [Markets].[NA]}", null, 80, 100, 700 );
    assertRows( "Partial", AMOUNT + " WHERE {[Markets].[Territory].Members}", null, 80, 100, 700 );
    assertRows( "Partial", AMOUNT + " WHERE {Except([Markets].[Territory].Members, {[Markets].[EMEA]})}", null, 700 );
    assertRows( "Partial", AMOUNT + " WHERE {TopCount([Product].[Line].Members, 1, [Measures].[Amount])}", null, 80, 100, 700 );
  }

  /** The queries Show details makes for subtotals, grand totals and the corner (CWBA-501) list only what the role sees. */
  @Test
  void totalsListOnlyTheRowsTheRoleSees() throws Exception {
    String countries = "Hierarchize(Intersect([Markets].[Country].Members, Descendants({[Markets].[EMEA].[France], [Markets].[NA].[USA]}, [Markets].[Country])))";
    // the subtotal of NA, the grand total of the countries shown, and the corner with lines across
    assertRows( "Partial", AMOUNT + " WHERE Intersect(Descendants([Markets].[NA], [Markets].[Country]), " + countries + ")", null, 700 );
    assertRows( "Partial", AMOUNT + " WHERE " + countries, null, 100, 700 );
    assertRows( "Partial", AMOUNT + " WHERE CrossJoin(" + countries + ", {[Product].[Cars], [Product].[Planes]})", null, 100, 700 );
    assertRows( "Two", AMOUNT + " WHERE CrossJoin(" + countries + ", {[Product].[Cars]})", null, 100, 700 );
    // a total of the whole hierarchy lists only what the role sees
    assertRows( "UsaOnly", AMOUNT, null, 700 );
    // a report saved by someone who sees more names a country this role can't see: no rows at all
    Response r = post( "Partial", AMOUNT + " WHERE Intersect(Descendants([Markets].[NA], [Markets].[Country]), {[Markets].[NA].[USA], [Markets].[NA].[Canada]})" );
    assertTrue( r.getStatus() >= 400 && !String.valueOf( r.getEntity() ).contains( "rows" ), String.valueOf( r.getEntity() ) );
  }

  @Test
  void severalPartlySeenHierarchiesAreAllLimited() throws Exception {
    assertRows( "Two", AMOUNT + " WHERE ([Calendar].[2004])", null, 500 );
    assertRows( "Two", AMOUNT + " WHERE CrossJoin({[Markets].[NA]}, {[Calendar].[2003]})", null, 700 );
  }

  @Test
  void aHierarchyWithoutAnAllMemberKeepsItsDefault() throws Exception {
    assertRows( "Year04", AMOUNT, null, 10, 60, 300, 500 );
    assertRows( null, AMOUNT, null, 40, 80, 100, 700 );
  }

  @Test
  void aRaggedHierarchyIsLimited() throws Exception {
    assertRows( "City", AMOUNT + " WHERE ([Place].[US])", null, 100 );
    // Mondrian's own number for All leaves out Vatican, which the role may see, so the rows come with the note
    assertRows( "City", AMOUNT, "don't add up", 100, 700 );
  }

  // ------------------------------------------------------------------ roll-up and several roles

  @Test
  void aNumberThatIncludesHiddenRowsGetsANote() throws Exception {
    assertRows( "Full", AMOUNT + " WHERE ([Markets].[NA])", "don't add up", 700 );
    assertRows( "Full", AMOUNT, "don't add up", 80, 100, 700 );
    assertRows( "Hidden", AMOUNT + " WHERE ([Markets].[NA])", "don't add up", 700 );
    assertRows( "Full", AMOUNT + " WHERE ([Markets].[EMEA])", null, 80, 100 );
  }

  @Test
  void severalRolesTogetherSeeWhatEitherSees() throws Exception {
    for ( String role : List.of( "UsaOnly,CanadaOnly", "Both" ) ) {
      assertRows( role, AMOUNT + " WHERE ([Markets].[NA])", null, 40, 700 );
      assertRows( role, AMOUNT, null, 40, 700 );
    }
    assertRows( "UsaOnly", AMOUNT + " WHERE ([Markets].[NA])", null, 700 );
  }

  // ------------------------------------------------------------------ columns

  @Test
  void chosenColumnsAreLimitedToTheSameRows() throws Exception {
    JsonNode out = ok( post( "Partial", AMOUNT + " WHERE ([Product].[Cars])", "[Product].[Line]", "[Markets].[Country]", "[Measures].[Amount]" ) );
    assertEquals( "[\"Line\",\"Amount\"]", out.path( "columns" ).toString() );
    assertEquals( "[\"[Markets].[Country]\"]", out.path( "omitted" ).toString() );
    assertEquals( List.of( 80.0, 100.0, 700.0 ), amounts( out ) );
  }

  @Test
  void theQueryTextCantAddColumnsOfItsOwn() throws Exception {
    for ( String end : List.of( " --", " //", "", " /*" ) ) {
      for ( String role : List.of( "Partial", "NoProduct" ) ) {
        String hidden = "Partial".equals( role ) ? "[Markets].[Country]" : "[Product].[Line]";
        Response r = post( role, AMOUNT + " WHERE ([Markets].[NA]) RETURN " + hidden + ", [Measures].[Amount]" + end, "[Measures].[Amount]" );
        assertTrue( r.getStatus() >= 400, role + end + ": " + r.getEntity() );
        assertFalse( String.valueOf( r.getEntity() ).contains( "rows" ), String.valueOf( r.getEntity() ) );
      }
    }
  }

  // ------------------------------------------------------------------ refused

  @Test
  void whatCantBeLimitedIsRefused() throws Exception {
    assertRefused( "Team", AMOUNT + " WHERE ([Staff].[Ann])", "only part of Staff" );
    assertRefused( "Team", AMOUNT, "only part of Staff" );
    assertRefused( "Year04", AMOUNT + " WHERE ([Markets].[Home])", "Home" );
    assertRefused( "Partial", AMOUNT + " WHERE {([Markets].[EMEA], [Product].[Cars]), ([Markets].[NA], [Product].[Planes])}", "combination" );
    assertRefused( "Partial", "SELECT {[Measures].[Amount]} ON COLUMNS, [Markets].[Territory].Members ON ROWS FROM [Sales]", "one cell" );
  }

  @Test
  void filtersThatLeaveNothingDontBecomeNoFilters() throws Exception {
    assertRefused( "Partial", AMOUNT + " WHERE {Filter([Product].[Line].Members, 1 = 0)}", "no rows" );
  }

  @Test
  void aRoleThatCantBeReadIsRefused() {
    OlapConnection unreadable = (OlapConnection) Proxy.newProxyInstance( getClass().getClassLoader(), new Class<?>[] { OlapConnection.class }, ( p, m, a ) -> {
      throw new java.sql.SQLException( "not a Mondrian connection" );
    } );
    assertThrows( DetailScope.Refused.class, () -> DetailScope.mondrian( unreadable ) );
  }

  @Test
  void aCheckThatFailsHalfwayIsRefused() throws Exception {
    try ( OlapConnection con = connect( "Partial" ) ) {
      CellSet cell = con.createStatement().executeOlapQuery( AMOUNT + " WHERE ([Markets].[NA])" );
      DetailScope.Access broken = new DetailScope.Access() {
        @Override
        public boolean all( Hierarchy h ) {
          return false;
        }

        @Override
        public boolean all( Member m ) throws Exception {
          throw new java.io.IOException( "gone" );
        }

        @Override
        public boolean parentChild( Hierarchy h ) {
          return false;
        }

        @Override
        public boolean addsUpVisibleOnly( Hierarchy h ) {
          return true;
        }
      };
      assertThrows( DetailScope.Refused.class, () -> new DetailScope( broken ).limitedQuery( cell ) );
    }
  }

  @Test
  void tooManyMembersAreRefused() throws Exception {
    try ( OlapConnection con = connect( "Partial" ) ) {
      CellSet cell = con.createStatement().executeOlapQuery( AMOUNT );
      assertThrows( DetailScope.Refused.class, () -> new DetailScope( DetailScope.mondrian( con ), 1 ).limitedQuery( cell ) );
    }
  }

  // ------------------------------------------------------------------ everyone else

  @Test
  void aRoleThatSeesEverythingKeepsItsQuery() throws Exception {
    for ( String role : new String[] { null, "NoProduct" } ) {
      try ( OlapConnection con = connect( role ) ) {
        CellSet cell = con.createStatement().executeOlapQuery( AMOUNT + " WHERE ([Markets].[NA])" );
        assertNull( new DetailScope( DetailScope.mondrian( con ) ).limitedQuery( cell ), String.valueOf( role ) );
      }
    }
    assertRows( null, AMOUNT + " WHERE ([Markets].[NA])", null, 40, 700 );
    assertRows( "NoProduct", AMOUNT + " WHERE ([Markets].[NA])", null, 40, 700 );
    assertRows( "Top", AMOUNT + " WHERE ([Markets].[NA])", null, 40, 700 );
  }

  @Test
  void otherRoutesDontRunADrillThroughStatement() throws Exception {
    String typed = "DRILLTHROUGH " + AMOUNT + " WHERE ([Markets].[NA])";
    assertEquals( 400, post( "Partial", typed ).getStatus() );
    OlapResource olap = resource( "Partial" );
    for ( String mdx : List.of( typed, " " + typed, "/* x */ " + typed, "-- x\n" + typed ) ) {
      assertTrue( olap.query( JSON.createObjectNode().put( "catalog", "c" ).put( "mdx", mdx ).toString() ).getStatus() >= 400, mdx );
    }
  }

  // ------------------------------------------------------------------ helpers

  /** The same rows with the default columns and with chosen ones, which take another path through Mondrian. */
  private static void assertRows( String role, String mdx, String note, double... expected ) throws Exception {
    assertRows( role, mdx, note, ok( post( role, mdx ) ), expected );
    assertRows( role, mdx, note, ok( post( role, mdx, "[Measures].[Amount]" ) ), expected );
  }

  private static void assertRows( String role, String mdx, String note, JsonNode out, double... expected ) {
    List<Double> want = new ArrayList<>();
    for ( double d : expected ) {
      want.add( d );
    }
    assertEquals( want, amounts( out ), role + ": " + mdx );
    if ( note == null ) {
      assertTrue( out.path( "note" ).isMissingNode(), role + ": " + mdx + ": " + out.path( "note" ) );
    } else {
      assertTrue( out.path( "note" ).asText().contains( note ), role + ": " + mdx + ": " + out.path( "note" ) );
    }
  }

  private static void assertRefused( String role, String mdx, String message ) throws Exception {
    Response r = post( role, mdx );
    assertEquals( 403, r.getStatus(), String.valueOf( r.getEntity() ) );
    assertTrue( String.valueOf( r.getEntity() ).contains( message ), String.valueOf( r.getEntity() ) );
  }

  private static JsonNode ok( Response r ) throws Exception {
    assertEquals( 200, r.getStatus(), String.valueOf( r.getEntity() ) );
    return r.getEntity() instanceof String ? JSON.readTree( (String) r.getEntity() ) : JSON.valueToTree( r.getEntity() );
  }

  /** The last column, the measure, smallest first. */
  private static List<Double> amounts( JsonNode out ) {
    List<Double> a = new ArrayList<>();
    out.path( "rows" ).forEach( r -> a.add( r.path( r.size() - 1 ).asDouble() ) );
    a.sort( null );
    return a;
  }

  private static Response post( String role, String mdx, String... fields ) {
    com.fasterxml.jackson.databind.node.ObjectNode body = JSON.createObjectNode().put( "catalog", "Roles" ).put( "mdx", mdx );
    for ( String f : fields ) {
      body.withArray( "fields" ).add( f );
    }
    return resource( role ).drillThrough( body.toString() );
  }

  private static OlapConnection connect( String role ) throws Exception {
    return driver.connect( "jdbc:mondrian:Jdbc=" + DB + ";JdbcUser=sa;JdbcPassword=;Catalog=" + new File( "src/test/resources/details-cube.xml" ).toURI() + ";"
      + ( role == null ? "" : "Role='" + role + "';" ), new Properties() ).unwrap( OlapConnection.class );
  }

  private static OlapResource resource( String role ) {
    IOlapService service = (IOlapService) Proxy.newProxyInstance( DetailRowsTest.class.getClassLoader(), new Class<?>[] { IOlapService.class }, ( p, m, a ) -> {
      if ( !"getConnection".equals( m.getName() ) ) {
        throw new UnsupportedOperationException( m.getName() );
      }
      return connect( role );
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
