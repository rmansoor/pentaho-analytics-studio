/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.olap;

import com.crosswalkdata.studio.analysis.ServerTexts;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.olap4j.Axis;
import org.olap4j.Cell;
import org.olap4j.CellSet;
import org.olap4j.CellSetAxis;
import org.olap4j.OlapConnection;
import org.olap4j.OlapStatement;
import org.olap4j.Position;
import org.olap4j.metadata.Cube;
import org.olap4j.metadata.Dimension;
import org.olap4j.metadata.Hierarchy;
import org.olap4j.metadata.Level;
import org.olap4j.metadata.Measure;
import org.olap4j.metadata.Member;
import org.olap4j.metadata.Property;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.olap4j.OlapException;
import org.pentaho.platform.api.engine.IPentahoSession;
import org.pentaho.platform.api.engine.PentahoAccessControlException;
import org.pentaho.platform.engine.core.system.PentahoSessionHolder;
import org.pentaho.platform.engine.core.system.PentahoSystem;
import org.pentaho.platform.plugin.action.olap.IOlapService;
import org.pentaho.platform.plugin.action.olap.IOlapServiceException;
import org.pentaho.studio.common.NoDataAccess;
import org.pentaho.studio.util.Json;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * OLAP endpoints used by the Analyzer workspace. Served at /pentaho/plugin/analytics-studio/api/olap/*.
 * All access goes through the platform IOlapService, so Mondrian role mapping and catalog
 * permissions of the calling user apply unchanged.
 */
@Path( "/analytics-studio/api/olap" )
public class OlapResource {
  private static final Log LOG = LogFactory.getLog( OlapResource.class );
  static final int MAX_MEMBERS = 5000;
  static final int MAX_CELLS = 250_000;

  protected IOlapService olap() {
    IOlapService s = PentahoSystem.get( IOlapService.class, "IOlapService", PentahoSessionHolder.getSession() );
    if ( s == null ) {
      s = PentahoSystem.get( IOlapService.class );
    }
    if ( s == null ) {
      throw new IllegalStateException( "IOlapService is not available on this server" );
    }
    return s;
  }

  protected IPentahoSession session() {
    return PentahoSessionHolder.getSession();
  }

  /**
   * A connection to {@code catalog} as the current user. The service tells a catalog without access from one that isn't
   * there; the user gets the same answer for both (CWBA-472).
   */
  public OlapConnection connect( String catalog ) throws Exception {
    try {
      return olap().getConnection( catalog, session() );
    } catch ( IOlapServiceException e ) {
      if ( isListed( catalog, e ) ) {
        throw e;
      }
      LOG.info( "Catalog " + catalog + " isn't there, or isn't open to the user: " + e.getMessage() );
      throw new NoDataAccess( catalog );
    }
  }

  /** Whether the catalog is there for the user, so that {@code e} is another failure. */
  private boolean isListed( String catalog, IOlapServiceException e ) {
    // the service asks for the folder's permissions; those of the data source itself show when Mondrian reads its schema
    if ( e.getReason() == IOlapServiceException.Reason.ACCESS_DENIED || rootMessage( e ).contains( "Virtual file is not readable" )
      || hasNoRoleIn( e ) ) {
      return false;
    }
    try {
      return olap().getCatalogNames( session() ).contains( catalog );
    } catch ( RuntimeException unknown ) {
      return true;
    }
  }

  /** Whether the model has roles and the user has none of them: the platform's role mapper then refuses the connection. */
  private static boolean hasNoRoleIn( Throwable e ) {
    for ( Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause() ) {
      if ( t instanceof PentahoAccessControlException ) {
        return true;
      }
    }
    return false;
  }

  private static final Pattern NO_CUBE = Pattern.compile( "MDX cube '(.+)' not found" );

  /** {@code e}, or the answer for a cube the query names that isn't there or is hidden from the user's role. */
  public static Exception orNoAccess( Exception e ) {
    Matcher m = NO_CUBE.matcher( rootMessage( e ) );
    return m.find() ? new NoDataAccess( m.group( 1 ) ) : e;
  }

  /**
   * The names of the catalog's cubes that the current user's roles allow, none when the catalog isn't open to them, or
   * null when it can't be read for another reason. The service's own list is the same for everybody (CWBA-485).
   */
  private Set<String> usableCubes( String catalog ) {
    try ( OlapConnection con = connect( catalog ) ) {
      Set<String> names = new HashSet<>();
      for ( org.olap4j.metadata.Catalog cat : con.getOlapCatalogs() ) {
        for ( org.olap4j.metadata.Schema s : cat.getSchemas() ) {
          for ( Cube c : s.getCubes() ) {
            names.add( c.getName() );
          }
        }
      }
      return names;
    } catch ( NoDataAccess e ) {
      return Set.of();
    } catch ( Exception e ) {
      LOG.warn( "The cubes of " + catalog + " are listed without the user's roles: " + rootMessage( e ) );
      return null;
    }
  }

  /** Lists every cube the current user can open: [{catalog, schema, cube}]. */
  @GET
  @Path( "/cubes" )
  @Produces( MediaType.APPLICATION_JSON )
  public Response cubes() {
    try {
      List<Map<String, Object>> out = new ArrayList<>();
      for ( IOlapService.Catalog c : olap().getCatalogs( session() ) ) {
        // without roles in the model, everybody who has the model has all its cubes
        boolean roles = c.getSchemas().stream().anyMatch( s -> s.getRoleNames() == null || !s.getRoleNames().isEmpty() );
        Set<String> usable = roles ? usableCubes( c.getName() ) : null;
        for ( IOlapService.Schema s : c.getSchemas() ) {
          for ( IOlapService.Cube cube : s.getCubes() ) {
            if ( usable != null && !usable.contains( cube.getName() ) ) {
              continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put( "catalog", c.getName() );
            m.put( "schema", s.getName() );
            m.put( "cube", cube.getName() );
            out.add( m );
          }
        }
      }
      return Json.ok( out );
    } catch ( Exception e ) {
      LOG.error( "cubes failed", e );
      return Json.error( 500, e.getMessage() );
    }
  }

  /** Dimension / hierarchy / level / measure tree for one cube. */
  @GET
  @Path( "/cube" )
  @Produces( MediaType.APPLICATION_JSON )
  public Response cube( @QueryParam( "catalog" ) String catalog, @QueryParam( "cube" ) String cubeName ) {
    if ( catalog == null || cubeName == null ) {
      return Json.error( 400, "catalog and cube are required" );
    }
    try {
      Map<String, Object> out = describeCube( catalog, cubeName );
      if ( out == null ) {
        throw new NoDataAccess( cubeName );
      }
      return Json.ok( out );
    } catch ( NoDataAccess e ) {
      return Json.error( 403, e.getMessage() );
    } catch ( Exception e ) {
      LOG.error( "cube metadata failed", e );
      return Json.error( 500, e.getMessage() );
    }
  }

  /** The cube's description as JSON, for the current user; null when there's no such cube. */
  public static JsonNode describe( String catalog, String cube ) throws Exception {
    Map<String, Object> out = new OlapResource().describeCube( catalog, cube );
    return out == null ? null : Json.MAPPER.valueToTree( out );
  }

  /**
   * The cube's tree as {@code GET cube} answers it, in the current user's session (only what they may see), or null
   * when there's no such cube. Also answers {@code xview.query}'s describe requests (CWBA-151).
   */
  Map<String, Object> describeCube( String catalog, String cubeName ) throws Exception {
    try ( OlapConnection con = connect( catalog ) ) {
      Cube cube = findCube( con, cubeName );
      if ( cube == null ) {
        return null;
      }
      Map<String, Object> out = new LinkedHashMap<>();
      out.put( "catalog", catalog );
      out.put( "cube", cube.getName() );
      out.put( "caption", cube.getCaption() );

      List<Map<String, Object>> measures = new ArrayList<>();
      Map<String, Map<String, String>> averages = averagePairs( cube.getMeasures() );
      for ( Measure m : cube.getMeasures() ) {
        if ( !m.isVisible() ) {
          continue;
        }
        Map<String, Object> mm = new LinkedHashMap<>();
        mm.put( "uniqueName", m.getUniqueName() );
        mm.put( "name", m.getName() );
        mm.put( "caption", m.getCaption() );
        mm.put( "description", m.getDescription() );
        mm.put( "aggregator", String.valueOf( m.getAggregator() ) );
        mm.put( "calculated", m.isCalculated() );
        if ( averages.containsKey( m.getUniqueName() ) ) {
          mm.put( "averageOf", averages.get( m.getUniqueName() ) );
        }
        Object fmt = safeProp( m, "FORMAT_STRING" );
        if ( fmt != null ) {
          mm.put( "formatString", String.valueOf( fmt ) );
        }
        measures.add( mm );
      }
      out.put( "measures", measures );

      List<Map<String, Object>> dims = new ArrayList<>();
      for ( Dimension d : cube.getDimensions() ) {
        if ( d.getDimensionType() == Dimension.Type.MEASURE || !d.isVisible() ) {
          continue;
        }
        Map<String, Object> dm = new LinkedHashMap<>();
        dm.put( "uniqueName", d.getUniqueName() );
        dm.put( "name", d.getName() );
        dm.put( "caption", d.getCaption() );
        dm.put( "type", String.valueOf( d.getDimensionType() ) );
        List<Map<String, Object>> hiers = new ArrayList<>();
        for ( Hierarchy h : d.getHierarchies() ) {
          if ( !h.isVisible() ) {
            continue;
          }
          Map<String, Object> hm = new LinkedHashMap<>();
          hm.put( "uniqueName", h.getUniqueName() );
          hm.put( "name", h.getName() );
          hm.put( "caption", h.getCaption() );
          hm.put( "hasAll", h.hasAll() );
          Member def = h.getDefaultMember();
          if ( def != null ) {
            hm.put( "allMember", h.hasAll() ? def.getUniqueName() : null );
          }
          int hidden = hiddenLevels( def );
          List<Map<String, Object>> levels = new ArrayList<>();
          for ( Level l : h.getLevels() ) {
            if ( l.getLevelType() == Level.Type.ALL || !l.isVisible() ) {
              continue;
            }
            Map<String, Object> lm = new LinkedHashMap<>();
            lm.put( "uniqueName", l.getUniqueName() );
            lm.put( "name", l.getName() );
            lm.put( "caption", l.getCaption() );
            lm.put( "depth", l.getDepth() + hidden );
            lm.put( "levelType", String.valueOf( l.getLevelType() ) );
            lm.put( "cardinality", l.getCardinality() );
            String df = annotation( l, "AnalyzerDateFormat" );
            if ( df != null ) {
              lm.put( "dateFormat", df );
            }
            levels.add( lm );
          }
          hm.put( "levels", levels );
          hiers.add( hm );
        }
        dm.put( "hierarchies", hiers );
        dims.add( dm );
      }
      out.put( "dimensions", dims );
      return out;
    }
  }

  /**
   * How many levels a role hides at the top of a hierarchy (CWBA-449). Mondrian counts a level's depth from the first
   * one the role shows, but a member's from the real top, and the table matches the two to find its labels.
   */
  private static int hiddenLevels( Member member ) {
    Member top = member;
    while ( top != null && top.getParentMember() != null ) {
      top = top.getParentMember();
    }
    return top == null ? 0 : Math.max( 0, top.getDepth() - top.getLevel().getDepth() );
  }

  /** Members of a level (for filter pickers / prompts). Optional case-insensitive search. */
  @GET
  @Path( "/members" )
  @Produces( MediaType.APPLICATION_JSON )
  public Response members( @QueryParam( "catalog" ) String catalog, @QueryParam( "cube" ) String cubeName,
                           @QueryParam( "level" ) String levelUniqueName, @QueryParam( "search" ) String search,
                           @QueryParam( "limit" ) Integer limit ) {
    if ( catalog == null || cubeName == null || levelUniqueName == null ) {
      return Json.error( 400, "catalog, cube and level are required" );
    }
    int max = limit == null || limit <= 0 ? 1000 : Math.min( limit, MAX_MEMBERS );
    try ( OlapConnection con = connect( catalog ) ) {
      Cube cube = findCube( con, cubeName );
      if ( cube == null ) {
        throw new NoDataAccess( cubeName );
      }
      Level level = findLevel( cube, levelUniqueName );
      if ( level == null ) {
        return Json.error( 404, "Level not found: " + levelUniqueName );
      }
      String needle = search == null ? null : search.toLowerCase();
      List<Map<String, Object>> out = new ArrayList<>();
      int total = 0;
      for ( Member m : level.getMembers() ) {
        String cap = m.getCaption();
        if ( needle != null && ( cap == null || !cap.toLowerCase().contains( needle ) ) ) {
          continue;
        }
        total++;
        if ( out.size() < max ) {
          out.add( member( m ) );
        }
      }
      Map<String, Object> res = new LinkedHashMap<>();
      res.put( "members", out );
      res.put( "total", total );
      res.put( "truncated", total > out.size() );
      return Json.ok( res );
    } catch ( NoDataAccess e ) {
      return Json.error( 403, e.getMessage() );
    } catch ( Exception e ) {
      LOG.error( "members failed", e );
      return Json.error( 500, e.getMessage() );
    }
  }

  /**
   * Executes MDX and returns a compact cell set.
   * Body: {"catalog": "...", "mdx": "SELECT ..."}
   */
  @POST
  @Path( "/query" )
  @Consumes( MediaType.APPLICATION_JSON )
  @Produces( MediaType.APPLICATION_JSON )
  public Response query( String body ) {
    try {
      return Json.ok( runQuery( Json.parse( body ) ) );
    } catch ( Json.BadRequest e ) {
      return Json.error( 400, e.getMessage() );
    } catch ( NoDataAccess e ) {
      return Json.error( 403, e.getMessage() );
    } catch ( Exception e ) {
      java.util.Optional<com.crosswalkdata.studio.analysis.QueryLimits.Exceeded> limit =
        com.crosswalkdata.studio.analysis.QueryLimits.of( e );
      if ( limit.isPresent() ) {
        // not a fault: the view asks for more than the server computes; the page says what to change (CWBA-1226)
        LOG.info( "MDX query stopped at a Mondrian result limit: " + rootMessage( e ) );
        return Response.status( com.crosswalkdata.studio.analysis.QueryLimits.STATUS )
          .type( jakarta.ws.rs.core.MediaType.APPLICATION_JSON_TYPE ).entity( limit.get().json() ).build();
      }
      LOG.warn( "MDX query failed: " + e.getMessage() );
      return Json.error( 500, rootMessage( e ) );
    }
  }

  /**
   * One MDX query for this endpoint and for the {@code xview.query} bean (OlapQueryProvider), which Studio
   * Dashboards uses to batch a dashboard's widget queries (CWBA-140): same checks, same session, same result.
   */
  public Map<String, Object> runQuery( JsonNode req ) throws Exception {
    long start = System.currentTimeMillis();
    String catalog = Json.required( req, "catalog" );
    String mdx = Json.required( req, "mdx" );
    String trimmed = mdx.trim().toUpperCase();
    if ( !( trimmed.startsWith( "SELECT" ) || trimmed.startsWith( "WITH" ) ) ) {
      throw new Json.BadRequest( "Only SELECT / WITH ... SELECT statements are allowed" );
    }
    return RETRY.run( catalog, () -> execute( catalog, mdx, start ) );
  }

  /** Retries Mondrian's cold-cube failures with a backoff (CWBA-188); shared, so retries per catalog take turns. */
  private static final ColdCubeRetry RETRY = new ColdCubeRetry( ColdCubeRetry.DELAYS_MS, Thread::sleep, OlapResource::isTransient );

  private Map<String, Object> execute( String catalog, String mdx, long start ) throws Exception {
    try ( OlapConnection con = connect( catalog );
          OlapStatement st = con.createStatement() ) {
      CellSet cs = st.executeOlapQuery( mdx );
      Map<String, Object> out = cellSetToJson( cs );
      out.put( "elapsedMs", System.currentTimeMillis() - start );
      return out;
    } catch ( OlapException e ) {
      throw orNoAccess( e );
    }
  }

  /**
   * Mondrian's "Query required more than N iterations": seen on :8090 when several dashboard widgets query a cube
   * at once right after a server start, while the same query alone succeeds. {@link ColdCubeRetry} tries again once
   * the other loads have finished.
   */
  static boolean isTransient( Throwable e ) {
    String m = rootMessage( e );
    return m != null && m.contains( "Query required more than" ) && m.contains( "iterations" );
  }

  /**
   * Drill-through: the fact rows behind one cell.
   * Body: {"catalog": "...", "mdx": "SELECT {[Measures].[Sales]} ON 0 FROM [Cube] WHERE (...)", "limit": 500,
   * "fields": ["[Markets].[Country]", "[Measures].[Quantity]"]}
   * The query must address exactly one cell; the browser builds it from the clicked cell's tuple. Without fields,
   * Mondrian returns only the levels the cell is sliced by and the measure; with them (levels and stored measures,
   * CWBA-146) it runs DRILLTHROUGH ... RETURN, so the rows show what each fact is (customer, product, order...).
   */
  @POST
  @Path( "/drillthrough" )
  @Consumes( MediaType.APPLICATION_JSON )
  @Produces( MediaType.APPLICATION_JSON )
  public Response drillThrough( String body ) {
    try {
      JsonNode req = Json.parse( body );
      String catalog = Json.required( req, "catalog" );
      String mdx = Json.required( req, "mdx" );
      int limit = Math.min( Math.max( req.path( "limit" ).asInt( 500 ), 1 ), 10_000 );
      if ( !mdx.trim().toUpperCase().startsWith( "SELECT" ) ) {
        return Json.error( 400, "Only a single-cell SELECT is allowed" );
      }
      List<String> fields = new ArrayList<>();
      for ( JsonNode f : req.path( "fields" ) ) {
        String name = f.asText( "" );
        if ( !isFieldName( name ) ) {
          return Json.error( 400, "Not a level or measure name: " + name );
        }
        fields.add( name );
      }
      try ( OlapConnection con = connect( catalog );
            OlapStatement st = con.createStatement() ) {
        // Always run as a plain query first: that refuses a RETURN or anything else the text tries to add, and says
        // which cell it is. The rows are then listed for a query the role sees in full.
        CellSet cs = st.executeOlapQuery( mdx );
        Cell cell = cs.getCell( 0 );
        Object shown = value( cell );
        DetailScope.Limited limited = new DetailScope( DetailScope.mondrian( con ) ).limitedQuery( cs );
        String note = null;
        if ( limited != null ) {
          mdx = limited.mdx;
          cell = con.createStatement().executeOlapQuery( mdx ).getCell( 0 );
          note = !limited.numberHasMore && sameValue( shown, value( cell ) ) ? null
            : ServerTexts.text( "details.partialNote" );
        }
        if ( !fields.isEmpty() ) {
          // RETURN lets the caller choose columns: only those the user's role sees in full (CWBA-146 review)
          Cube cube = cs.getMetaData().getCube();
          FieldCheck check = checkFields( fields, fieldHierarchies( cube ), roleSeesAll( con, cube ) );
          if ( !check.omitted.isEmpty() ) {
            LOG.warn( "drill-through: left out fields the role can't see in full: " + check.omitted );
          }
          if ( !check.allowed.isEmpty() ) {
            try ( OlapStatement drill = con.createStatement();
                  java.sql.ResultSet rs = drill.executeQuery( drillThroughStatement( mdx, limit, check.allowed ) ) ) {
              Map<String, Object> out = rows( rs, limit );
              if ( !check.omitted.isEmpty() ) {
                out.put( "omitted", check.omitted );
              }
              return Json.ok( withNote( out, note ) );
            }
          }
        }
        try ( java.sql.ResultSet rs = cell.drillThrough() ) {
          if ( rs == null ) {
            return Json.error( 400, "Drill-through is not available for this value" );
          }
          return Json.ok( withNote( rows( rs, limit ), note ) );
        }
      }
    } catch ( DetailScope.Refused e ) {
      return Json.error( 403, e.getMessage() );
    } catch ( Json.BadRequest e ) {
      return Json.error( 400, e.getMessage() );
    } catch ( NoDataAccess e ) {
      return Json.error( 403, e.getMessage() );
    } catch ( Exception e ) {
      if ( orNoAccess( e ) instanceof NoDataAccess refused ) {
        return Json.error( 403, refused.getMessage() );
      }
      LOG.warn( "drill-through failed: " + e.getMessage() );
      return Json.error( 500, rootMessage( e ) );
    }
  }

  private static Object value( Cell cell ) {
    return cell.isNull() || cell.isError() ? null : cell.getValue();
  }

  private static boolean sameValue( Object a, Object b ) {
    if ( a instanceof Number && b instanceof Number ) {
      double x = ( (Number) a ).doubleValue();
      double y = ( (Number) b ).doubleValue();
      return Math.abs( x - y ) <= 1e-9 * Math.max( 1, Math.max( Math.abs( x ), Math.abs( y ) ) );
    }
    return java.util.Objects.equals( a, b );
  }

  private static Map<String, Object> withNote( Map<String, Object> out, String note ) {
    if ( note != null ) {
      out.put( "note", note );
    }
    return out;
  }

  /** A bracketed level or measure name, e.g. [Markets].[Country] (no quotes, functions or nested brackets). */
  private static final java.util.regex.Pattern FIELD = java.util.regex.Pattern.compile( "\\[[^\\[\\]]{1,200}\\](\\.\\[[^\\[\\]]{1,200}\\]){1,4}" );

  static boolean isFieldName( String name ) {
    return name != null && FIELD.matcher( name ).matches();
  }

  /** Requested drill-through fields, split into those the role may have and those left out. */
  static final class FieldCheck {
    final List<String> allowed;
    final List<String> omitted;

    FieldCheck( List<String> allowed, List<String> omitted ) {
      this.allowed = allowed;
      this.omitted = omitted;
    }
  }

  /**
   * The fields a role may get back through DRILLTHROUGH ... RETURN (CWBA-146 review): a level or measure of the cube
   * as the user's connection describes it (a hierarchy the role can't see isn't described at all), whose hierarchy
   * the role sees in full. A hierarchy with only some members granted is left out too: its fact rows could name
   * members outside the grant.
   */
  static FieldCheck checkFields( List<String> fields, Map<String, String> fieldHierarchy, java.util.function.Predicate<String> seesAll ) {
    List<String> allowed = new ArrayList<>();
    List<String> omitted = new ArrayList<>();
    for ( String f : fields ) {
      String h = fieldHierarchy.get( f );
      if ( h != null && seesAll.test( h ) ) {
        allowed.add( f );
      } else {
        omitted.add( f );
      }
    }
    return new FieldCheck( allowed, omitted );
  }

  /** Each level and measure of the cube, as the user's connection describes it, with its hierarchy. */
  static Map<String, String> fieldHierarchies( Cube cube ) {
    Map<String, String> out = new java.util.HashMap<>();
    for ( Dimension d : cube.getDimensions() ) {
      for ( Hierarchy h : d.getHierarchies() ) {
        for ( Level l : h.getLevels() ) {
          out.put( l.getUniqueName(), h.getUniqueName() );
        }
      }
    }
    for ( org.olap4j.metadata.Measure m : cube.getMeasures() ) {
      out.put( m.getUniqueName(), m.getHierarchy().getUniqueName() );
    }
    return out;
  }

  /**
   * Whether the connection's role sees a hierarchy in full (Mondrian's Access.ALL), through Mondrian's own Role by
   * reflection (its olap4j classes are package-private). Anything that can't be read counts as no: drill-through
   * then falls back to Mondrian's default columns.
   */
  static java.util.function.Predicate<String> roleSeesAll( OlapConnection con, Cube cube ) {
    try {
      ClassLoader cl = con.getClass().getClassLoader();
      Class<?> mConnection = Class.forName( "mondrian.olap.Connection", false, cl );
      Class<?> mHierarchy = Class.forName( "mondrian.olap.Hierarchy", false, cl );
      Class<?> mRole = Class.forName( "mondrian.olap.Role", false, cl );
      Object role = mConnection.getMethod( "getRole" ).invoke( con.unwrap( mConnection ) );
      java.lang.reflect.Method access = mRole.getMethod( "getAccess", mHierarchy );
      Map<String, Hierarchy> byName = new java.util.HashMap<>();
      for ( Dimension d : cube.getDimensions() ) {
        for ( Hierarchy h : d.getHierarchies() ) {
          byName.put( h.getUniqueName(), h );
        }
      }
      return name -> {
        Hierarchy h = byName.get( name );
        if ( h == null ) {
          return false;
        }
        try {
          return "ALL".equals( String.valueOf( access.invoke( role, ( (org.olap4j.OlapWrapper) h ).unwrap( mHierarchy ) ) ) );
        } catch ( Throwable t ) {
          LOG.warn( "drill-through: couldn't read the role's access to " + name + ": " + t );
          return false;
        }
      };
    } catch ( Throwable t ) {
      LOG.warn( "drill-through: couldn't read the connection's role, so no fields are returned: " + t );
      return name -> false;
    }
  }

  /** DRILLTHROUGH for a single-cell SELECT, one row more than shown so a cut-off can be told apart. */
  static String drillThroughStatement( String mdx, int limit, List<String> fields ) {
    return "DRILLTHROUGH MAXROWS " + ( limit + 1 ) + " " + mdx.trim() + "\nRETURN " + String.join( ", ", fields );
  }

  /** The first {@code limit} rows of a drill-through, with its column labels and whether there were more. */
  static Map<String, Object> rows( java.sql.ResultSet rs, int limit ) throws java.sql.SQLException {
    java.sql.ResultSetMetaData md = rs.getMetaData();
    List<String> cols = new ArrayList<>();
    for ( int i = 1; i <= md.getColumnCount(); i++ ) {
      cols.add( md.getColumnLabel( i ) );
    }
    List<List<Object>> rows = new ArrayList<>();
    boolean truncated = false;
    while ( rs.next() ) {
      if ( rows.size() >= limit ) {
        truncated = true;
        break;
      }
      List<Object> row = new ArrayList<>( cols.size() );
      for ( int i = 1; i <= cols.size(); i++ ) {
        row.add( Json.value( rs.getObject( i ) ) );
      }
      rows.add( row );
    }
    Map<String, Object> out = new LinkedHashMap<>();
    out.put( "columns", cols );
    out.put( "rows", rows );
    out.put( "truncated", truncated );
    return out;
  }

  static Map<String, Object> cellSetToJson( CellSet cs ) {
    List<CellSetAxis> axes = cs.getAxes();
    CellSetAxis colAxis = axes.size() > 0 ? axes.get( Axis.COLUMNS.axisOrdinal() ) : null;
    CellSetAxis rowAxis = axes.size() > 1 ? axes.get( Axis.ROWS.axisOrdinal() ) : null;
    List<List<Map<String, Object>>> cols = positions( colAxis );
    List<List<Map<String, Object>>> rows = positions( rowAxis );
    int nc = Math.max( 1, cols.size() );
    int nr = Math.max( 1, rows.size() );
    if ( colAxis != null && rowAxis != null && (long) nc * nr > MAX_CELLS ) {
      throw new IllegalStateException( "Result too large (" + ( (long) nc * nr )
        + " cells). Add filters or reduce the number of levels." );
    }
    List<List<Object[]>> cells = new ArrayList<>();
    if ( colAxis != null ) {
      for ( int r = 0; r < ( rowAxis == null ? 1 : rows.size() ); r++ ) {
        List<Object[]> row = new ArrayList<>( cols.size() );
        for ( int c = 0; c < cols.size(); c++ ) {
          Cell cell = rowAxis == null ? cs.getCell( c ) : cs.getCell( colAxis.getPositions().get( c ),
            rowAxis.getPositions().get( r ) );
          Object v = cell.isNull() || cell.isError() ? null : cell.getValue();
          if ( v instanceof Number ) {
            v = ( (Number) v ).doubleValue();
          } else if ( v != null ) {
            v = String.valueOf( v );
          }
          // Mondrian's |text|style=colour form is split here, so the grid shows the text in that colour (CWBA-476)
          StyledValue f = StyledValue.of( cell.getFormattedValue() );
          row.add( f.style == null ? new Object[] { v, f.text } : new Object[] { v, f.text, f.style } );
        }
        cells.add( row );
      }
    }
    Map<String, Object> out = new LinkedHashMap<>();
    out.put( "columns", cols );
    out.put( "rows", rows );
    out.put( "cells", cells );
    return out;
  }

  private static List<List<Map<String, Object>>> positions( CellSetAxis axis ) {
    List<List<Map<String, Object>>> out = new ArrayList<>();
    if ( axis == null ) {
      return out;
    }
    for ( Position p : axis.getPositions() ) {
      List<Map<String, Object>> tuple = new ArrayList<>();
      for ( Member m : p.getMembers() ) {
        tuple.add( member( m ) );
      }
      out.add( tuple );
    }
    return out;
  }

  static Map<String, Object> member( Member m ) {
    Map<String, Object> mm = new LinkedHashMap<>();
    mm.put( "u", m.getUniqueName() );
    mm.put( "c", m.getCaption() );
    mm.put( "l", m.getLevel().getUniqueName() );
    mm.put( "h", m.getHierarchy().getUniqueName() );
    mm.put( "d", m.getDepth() );
    try {
      mm.put( "k", m.getChildMemberCount() > 0 );
    } catch ( Exception ignore ) {
      mm.put( "k", false );
    }
    String key = key( m );
    if ( key != null ) {
      mm.put( "key", key );
    }
    return mm;
  }

  /**
   * The member's key as text (CWBA-141): what a dashboard matches against a report column bound "by key", e.g.
   * 2004 for [Time].[2004]. None for measures, the All member, or calculated members.
   */
  static String key( Member m ) {
    try {
      if ( m.getMemberType() == Member.Type.MEASURE || m.getMemberType() == Member.Type.ALL
        || m.getMemberType() == Member.Type.FORMULA || m.isCalculated() ) {
        return null;
      }
      Object k = m.getPropertyValue( Property.StandardMemberProperty.MEMBER_KEY );
      if ( k == null ) {
        return null;
      }
      if ( k instanceof Number ) {
        double d = ( (Number) k ).doubleValue();
        if ( d == Math.rint( d ) && Math.abs( d ) < 1e15 ) {
          return Long.toString( (long) d ); // 2004, not 2004.0
        }
      }
      return String.valueOf( k );
    } catch ( Exception e ) {
      return null;
    }
  }

  private static Object safeProp( Member m, String name ) {
    try {
      return m.getPropertyValue( m.getProperties().get( name ) );
    } catch ( Exception e ) {
      return null;
    }
  }

  /**
   * Reads a schema annotation of a level (e.g. AnalyzerDateFormat). olap4j has no API for annotations,
   * so this goes through Mondrian's own Level by reflection; returns null on any other OLAP engine.
   */
  static String annotation( Level level, String name ) {
    try {
      if ( !( level instanceof org.olap4j.OlapWrapper ) ) {
        return null;
      }
      // Mondrian's olap4j classes are package-private: call only through public interfaces.
      ClassLoader cl = level.getClass().getClassLoader();
      Class<?> mondrianLevel = Class.forName( "mondrian.olap.Level", false, cl );
      Class<?> annotated = Class.forName( "mondrian.olap.Annotated", false, cl );
      Class<?> annotationType = Class.forName( "mondrian.olap.Annotation", false, cl );
      Object ml = ( (org.olap4j.OlapWrapper) level ).unwrap( mondrianLevel );
      if ( !annotated.isInstance( ml ) ) {
        return null;
      }
      Object map = annotated.getMethod( "getAnnotationMap" ).invoke( ml );
      Object a = map instanceof Map ? ( (Map<?, ?>) map ).get( name ) : null;
      if ( a == null ) {
        return null;
      }
      Object v = annotationType.getMethod( "getValue" ).invoke( a );
      return v == null ? null : String.valueOf( v );
    } catch ( Throwable t ) {
      LOG.debug( "No annotation " + name + " on " + level.getUniqueName() + ": " + t );
      return null;
    }
  }

  /**
   * For each average, a sum and a count of the same column of the same fact table, when the cube has both, hidden or
   * not (CWBA-416). Totals work the average out from them: they roll up quickly and over any number of members. Mondrian's
   * count of a column counts its values that aren't empty, as its average does. Nothing on another OLAP engine.
   */
  static Map<String, Map<String, String>> averagePairs( List<Measure> all ) {
    Map<String, Map<String, String>> out = new LinkedHashMap<>();
    Map<String, String> sums = new LinkedHashMap<>();
    Map<String, String> counts = new LinkedHashMap<>();
    List<String[]> averages = new ArrayList<>();
    for ( Measure m : all ) {
      Measure.Aggregator a = m.getAggregator();
      if ( m.isCalculated() || a != Measure.Aggregator.SUM && a != Measure.Aggregator.COUNT && a != Measure.Aggregator.AVG ) {
        continue;
      }
      String column = storedColumn( m );
      if ( column == null ) {
        continue;
      }
      if ( a == Measure.Aggregator.AVG ) {
        averages.add( new String[] { column, m.getUniqueName() } );
      } else {
        ( a == Measure.Aggregator.SUM ? sums : counts ).putIfAbsent( column, m.getUniqueName() );
      }
    }
    for ( String[] avg : averages ) {
      if ( sums.containsKey( avg[ 0 ] ) && counts.containsKey( avg[ 0 ] ) ) {
        Map<String, String> pair = new LinkedHashMap<>();
        pair.put( "sum", sums.get( avg[ 0 ] ) );
        pair.put( "count", counts.get( avg[ 0 ] ) );
        out.put( avg[ 1 ], pair );
      }
    }
    return out;
  }

  /** The fact table's cube and the column a stored measure reads, as Mondrian's schema says; null when it can't tell. */
  private static String storedColumn( Measure m ) {
    try {
      if ( !( m instanceof org.olap4j.OlapWrapper ) ) {
        return null;
      }
      ClassLoader cl = m.getClass().getClassLoader();
      Class<?> stored = Class.forName( "mondrian.rolap.RolapStoredMeasure", false, cl );
      Object sm = ( (org.olap4j.OlapWrapper) m ).unwrap( Class.forName( "mondrian.olap.Member", false, cl ) );
      if ( !stored.isInstance( sm ) ) {
        return null;
      }
      Object expression = stored.getMethod( "getMondrianDefExpression" ).invoke( sm );
      Object cube = stored.getMethod( "getCube" ).invoke( sm );
      if ( expression == null || cube == null ) {
        return null;
      }
      Object generic = Class.forName( "mondrian.olap.MondrianDef$Expression", false, cl ).getMethod( "getGenericExpression" ).invoke( expression );
      Object name = Class.forName( "mondrian.olap.OlapElement", false, cl ).getMethod( "getName" ).invoke( cube );
      return generic == null ? null : name + "\u0000" + generic;
    } catch ( Throwable t ) {
      LOG.debug( "No column for " + m.getUniqueName() + ": " + t );
      return null;
    }
  }

  static Cube findCube( OlapConnection con, String name ) throws Exception {
    for ( org.olap4j.metadata.Catalog cat : con.getOlapCatalogs() ) {
      for ( org.olap4j.metadata.Schema s : cat.getSchemas() ) {
        Cube c = s.getCubes().get( name );
        if ( c != null ) {
          return c;
        }
      }
    }
    return null;
  }

  static Level findLevel( Cube cube, String uniqueName ) {
    for ( Dimension d : cube.getDimensions() ) {
      for ( Hierarchy h : d.getHierarchies() ) {
        for ( Level l : h.getLevels() ) {
          if ( l.getUniqueName().equals( uniqueName ) ) {
            return l;
          }
        }
      }
    }
    return null;
  }

  static String rootMessage( Throwable t ) {
    Throwable r = t;
    while ( r.getCause() != null && r.getCause() != r ) {
      r = r.getCause();
    }
    String m = r.getMessage();
    return m == null ? r.getClass().getSimpleName() : m;
  }
}
