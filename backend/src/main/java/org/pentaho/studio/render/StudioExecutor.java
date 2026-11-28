package org.pentaho.studio.render;

import com.fasterxml.jackson.databind.JsonNode;
import org.olap4j.Cell;
import org.olap4j.CellSet;
import org.olap4j.CellSetAxis;
import org.olap4j.OlapConnection;
import org.olap4j.OlapStatement;
import org.olap4j.Position;
import org.olap4j.metadata.Member;
import org.pentaho.platform.engine.core.system.PentahoSessionHolder;
import org.pentaho.platform.engine.core.system.PentahoSystem;
import org.pentaho.platform.plugin.action.olap.IOlapService;
import org.pentaho.studio.meta.MetadataResource;
import org.pentaho.studio.util.Json;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Runs a saved Studio file on the server, without a browser, and returns a display table.
 * Analyses carry an execution snapshot ("exec": the MDX the editor generated when saving);
 * reports carry their structured metadata query. Used by scheduling and server-side PDF/CSV export.
 */
public class StudioExecutor {

  public TableData toTable( JsonNode file ) throws Exception {
    return toTable( file, StudioParams.none() );
  }

  /** Runs the file with parameter overrides (per-schedule values, dashboard parameters). */
  public TableData toTable( JsonNode file, StudioParams params ) throws Exception {
    String kind = Json.text( file, "kind", "" );
    if ( "analysis".equals( kind ) ) {
      return analysis( file, params );
    }
    if ( "report".equals( kind ) ) {
      return report( file, params );
    }
    throw new Json.BadRequest( "Only analyses and reports can be exported or scheduled (got '" + kind + "')" );
  }

  // ------------------------------------------------------------------ analysis
  private TableData analysis( JsonNode f, StudioParams params ) throws Exception {
    JsonNode exec = f.path( "exec" );
    String mdx = params.applyMdx( Json.text( exec, "mdx", null ), exec.path( "params" ) );
    if ( mdx == null || !mdx.trim().toUpperCase( Locale.ROOT ).matches( "^(WITH|SELECT)[\\s\\S]*" ) ) {
      throw new Json.BadRequest( "This analysis has no saved query yet. Open it in Analytics Studio and save it once." );
    }
    Map<String, String> measureCaptions = new HashMap<>();
    exec.path( "measureCaptions" ).fields().forEachRemaining( e -> measureCaptions.put( e.getKey(), e.getValue().asText() ) );
    List<String[]> rowLevels = new ArrayList<>(); // {level, hierarchy, caption}
    f.path( "rows" ).forEach( r -> rowLevels.add( new String[] { r.path( "level" ).asText(), r.path( "hierarchy" ).asText(),
      r.path( "caption" ).asText() } ) );

    TableData t = new TableData();
    t.title = Json.text( f, "title", "Analysis" );
    t.subtitle = filterText( exec, params );
    t.view = Json.text( f, "view", "table" );
    t.labelColumns = rowLevels.size();
    String catalog = Json.required( f, "catalog" );
    IOlapService olap = PentahoSystem.get( IOlapService.class, "IOlapService", PentahoSessionHolder.getSession() );
    if ( olap == null ) {
      olap = PentahoSystem.get( IOlapService.class );
    }
    try ( OlapConnection con = olap.getConnection( catalog, PentahoSessionHolder.getSession() );
          OlapStatement st = con.createStatement() ) {
      CellSet cs = st.executeOlapQuery( mdx );
      CellSetAxis cols = cs.getAxes().get( 0 );
      CellSetAxis rows = cs.getAxes().size() > 1 ? cs.getAxes().get( 1 ) : null;
      List<String> colKeys = new ArrayList<>();
      for ( String[] rl : rowLevels ) {
        t.headers.add( rl[ 2 ] );
        t.numeric.add( false );
        t.keys.add( null );
      }
      for ( Position p : cols.getPositions() ) {
        List<String> parts = new ArrayList<>();
        StringBuilder key = new StringBuilder();
        String measure = null;
        for ( Member m : p.getMembers() ) {
          key.append( m.getUniqueName() ).append( '|' );
          if ( m.getMemberType() == Member.Type.MEASURE || m.getHierarchy().getUniqueName().equals( "[Measures]" ) ) {
            measure = m.getUniqueName();
            parts.add( measureCaptions.getOrDefault( m.getUniqueName(), m.getCaption() ) );
          } else {
            parts.add( m.getCaption() );
          }
        }
        colKeys.add( key.toString() );
        t.headers.add( String.join( " / ", parts ) );
        t.numeric.add( true );
        t.keys.add( measure );
      }
      int nr = rows == null ? 1 : rows.getPositionCount();
      for ( int r = 0; r < nr; r++ ) {
        List<String> cells = new ArrayList<>();
        List<Object> raw = new ArrayList<>();
        if ( rows != null ) {
          List<Member> tuple = rows.getPositions().get( r ).getMembers();
          for ( String[] rl : rowLevels ) {
            String cap = "";
            for ( Member m : tuple ) {
              if ( m.getHierarchy().getUniqueName().equals( rl[ 1 ] ) ) {
                Member a = m;
                while ( a != null && !a.getLevel().getUniqueName().equals( rl[ 0 ] ) ) {
                  a = a.getParentMember();
                }
                cap = a == null ? "" : a.getCaption();
              }
            }
            cells.add( cap );
            raw.add( cap );
          }
        }
        for ( int c = 0; c < cols.getPositionCount(); c++ ) {
          Cell cell = rows == null ? cs.getCell( c ) : cs.getCell( cols.getPositions().get( c ), rows.getPositions().get( r ) );
          Object v = cell.isNull() || cell.isError() ? null : cell.getValue();
          cells.add( v == null ? "" : cell.getFormattedValue() );
          raw.add( v instanceof Number ? ( (Number) v ).doubleValue() : v );
        }
        t.addRow( TableData.RowKind.DATA, cells, raw );
      }
      String totalsMdx = params.applyMdx( Json.text( exec, "totalsMdx", null ), exec.path( "params" ) );
      if ( totalsMdx != null && rows != null && !rowLevels.isEmpty() ) {
        try ( OlapStatement st2 = con.createStatement() ) {
          CellSet ts = st2.executeOlapQuery( totalsMdx );
          Map<String, Cell> byKey = new HashMap<>();
          CellSetAxis tcols = ts.getAxes().get( 0 );
          for ( int c = 0; c < tcols.getPositionCount(); c++ ) {
            StringBuilder key = new StringBuilder();
            for ( Member m : tcols.getPositions().get( c ).getMembers() ) {
              key.append( m.getUniqueName() ).append( '|' );
            }
            byKey.put( key.toString(), ts.getCell( c ) );
          }
          List<String> cells = new ArrayList<>();
          List<Object> raw = new ArrayList<>();
          for ( int i = 0; i < rowLevels.size(); i++ ) {
            cells.add( i == 0 ? "Grand total" : "" );
            raw.add( i == 0 ? "Grand total" : "" );
          }
          for ( String k : colKeys ) {
            Cell cell = byKey.get( k );
            Object v = cell == null || cell.isNull() || cell.isError() ? null : cell.getValue();
            cells.add( v == null ? "" : cell.getFormattedValue() );
            raw.add( v instanceof Number ? ( (Number) v ).doubleValue() : null );
          }
          t.addRow( TableData.RowKind.TOTAL, cells, raw );
        }
      }
    }
    return t;
  }

  // ------------------------------------------------------------------ report
  private TableData report( JsonNode f, StudioParams params ) {
    JsonNode query = f.path( "exec" ).path( "query" );
    if ( query.isMissingNode() || query.isNull() ) {
      throw new Json.BadRequest( "This report has no saved query yet. Open it in Analytics Studio and save it once." );
    }
    Map<String, Object> res = new MetadataResource().runQuery( params.applyReport( query ) );
    @SuppressWarnings( "unchecked" )
    List<List<Object>> rows = (List<List<Object>>) res.get( "rows" );
    List<JsonNode> groups = new ArrayList<>();
    f.path( "groups" ).forEach( groups::add );
    List<JsonNode> cols = new ArrayList<>();
    f.path( "columns" ).forEach( cols::add );

    TableData t = new TableData();
    t.title = Json.text( f, "title", "Report" );
    String sub = Json.text( f.path( "options" ), "subtitle", "" );
    List<String> overridden = params.describe( f.path( "exec" ).path( "params" ) );
    t.subtitle = overridden.isEmpty() ? sub : ( sub.isEmpty() ? "" : sub + "  ·  " ) + String.join( "; ", overridden );
    t.truncated = Boolean.TRUE.equals( res.get( "truncated" ) );
    for ( JsonNode c : cols ) {
      t.headers.add( Json.text( c, "caption", "" ) );
      t.numeric.add( "NUMERIC".equals( Json.text( c, "dataType", "" ) ) );
      t.keys.add( Json.text( c, "column", null ) );
    }
    int g = groups.size();
    String prevKey = null;
    double[] sums = new double[ cols.size() ];
    int[] counts = new int[ cols.size() ];
    for ( List<Object> row : rows ) {
      if ( g > 0 ) {
        StringBuilder key = new StringBuilder();
        for ( int i = 0; i < g; i++ ) {
          key.append( i > 0 ? "  ·  " : "" ).append( Json.text( groups.get( i ), "caption", "" ) ).append( ": " )
            .append( row.get( i ) == null ? "(empty)" : row.get( i ) );
        }
        if ( !key.toString().equals( prevKey ) ) {
          List<String> head = new ArrayList<>();
          head.add( key.toString() );
          t.addRow( TableData.RowKind.GROUP, head, new ArrayList<>( head ) );
          prevKey = key.toString();
        }
      }
      List<String> cells = new ArrayList<>();
      List<Object> raw = new ArrayList<>();
      for ( int i = 0; i < cols.size(); i++ ) {
        Object v = g + i < row.size() ? row.get( g + i ) : null;
        cells.add( format( v, cols.get( i ).path( "format" ) ) );
        raw.add( v );
        if ( v instanceof Number ) {
          sums[ i ] += ( (Number) v ).doubleValue();
        }
        if ( v != null ) {
          counts[ i ]++;
        }
      }
      t.addRow( TableData.RowKind.DATA, cells, raw );
    }
    boolean anySummary = false;
    List<String> total = new ArrayList<>();
    List<Object> totalRaw = new ArrayList<>();
    for ( int i = 0; i < cols.size(); i++ ) {
      String s = Json.text( cols.get( i ), "summary", "NONE" );
      Object v = null;
      if ( "SUM".equals( s ) ) {
        v = sums[ i ];
      } else if ( "AVERAGE".equals( s ) && counts[ i ] > 0 ) {
        v = sums[ i ] / counts[ i ];
      } else if ( "COUNT".equals( s ) ) {
        v = (double) counts[ i ];
      }
      anySummary |= v != null;
      total.add( v == null ? ( i == 0 ? "Grand total" : "" ) : format( v, cols.get( i ).path( "format" ) ) );
      totalRaw.add( v );
    }
    if ( anySummary && !rows.isEmpty() && f.path( "options" ).path( "showGrandTotal" ).asBoolean( true ) ) {
      t.addRow( TableData.RowKind.TOTAL, total, totalRaw );
    }
    return t;
  }

  /**
   * Filter description for the subtitle. {@code exec.filterParts} ([{param, text}]) lets overridden
   * parameters show their run-time values; older files only have {@code filterText}.
   */
  static String filterText( JsonNode exec, StudioParams params ) {
    JsonNode parts = exec.path( "filterParts" );
    if ( !parts.isArray() ) {
      return Json.text( exec, "filterText", "" );
    }
    Map<String, JsonNode> defs = new HashMap<>();
    exec.path( "params" ).forEach( p -> defs.put( Json.text( p, "name", "" ), p ) );
    List<String> out = new ArrayList<>();
    for ( JsonNode part : parts ) {
      String name = Json.text( part, "param", null );
      JsonNode def = name == null ? null : defs.get( name );
      if ( def != null && params.has( name ) ) {
        List<String> caps = new ArrayList<>();
        params.effective( def ).forEach( v -> caps.add( v.c ) );
        out.add( Json.text( def, "label", name ) + ( Json.text( def, "mode", "include" ).equals( "exclude" ) ? " excludes " : ": " )
          + ( caps.isEmpty() ? "All" : String.join( ", ", caps ) ) );
      } else {
        String text = Json.text( part, "text", "" );
        if ( !text.isEmpty() ) {
          out.add( text );
        }
      }
    }
    return String.join( "; ", out );
  }

  /** Number formatting that mirrors the editor's NumberFormat (category, decimals, currency, scale). */
  static String format( Object v, JsonNode fmt ) {
    if ( v == null ) {
      return "";
    }
    if ( !( v instanceof Number ) ) {
      String s = String.valueOf( v );
      return s.length() >= 10 && s.charAt( 4 ) == '-' && s.contains( "T00:00:00" ) ? s.substring( 0, 10 ) : s;
    }
    double d = ( (Number) v ).doubleValue();
    String cat = Json.text( fmt, "category", "default" );
    int dec = fmt.path( "decimals" ).asInt( "default".equals( cat ) ? ( d == Math.rint( d ) ? 0 : 2 ) : 0 );
    StringBuilder pattern = new StringBuilder( "#,##0" );
    if ( dec > 0 ) {
      pattern.append( '.' ).append( "0".repeat( Math.min( dec, 10 ) ) );
    }
    DecimalFormat df = new DecimalFormat( pattern.toString(), DecimalFormatSymbols.getInstance( Locale.US ) );
    if ( "percent".equals( cat ) ) {
      return df.format( d * 100 ) + "%";
    }
    String scale = Json.text( fmt, "scale", "none" );
    String suffix = "";
    switch ( scale ) {
      case "K":
        d /= 1e3;
        suffix = "K";
        break;
      case "M":
        d /= 1e6;
        suffix = "M";
        break;
      case "B":
        d /= 1e9;
        suffix = "B";
        break;
      default:
        break;
    }
    String s = df.format( BigDecimal.valueOf( d ).setScale( Math.min( dec, 10 ), RoundingMode.HALF_UP ) ) + suffix;
    if ( "currency".equals( cat ) ) {
      String sym = Json.text( fmt, "currencySymbol", "$" );
      return d < 0 ? "-" + sym + s.substring( 1 ) : sym + s;
    }
    return s;
  }
}
