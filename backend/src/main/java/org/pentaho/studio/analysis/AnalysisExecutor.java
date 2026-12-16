package org.pentaho.studio.analysis;

import com.fasterxml.jackson.databind.JsonNode;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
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
import org.pentaho.studio.util.Json;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.pentaho.studio.render.Formats;
import org.pentaho.studio.render.StudioParams;
import org.pentaho.studio.render.TableData;

/**
 * Runs a saved analysis (.xview with its {@code exec.mdx} snapshot) through Mondrian (olap4j) and lays the
 * cell set out as display-ready {@link TableData}. Used by server-side PDF/CSV export, scheduling and the
 * {@code xview.tableData} bean (dashboards).
 */
public class AnalysisExecutor {
  private static final Log LOG = LogFactory.getLog( AnalysisExecutor.class );

  public TableData toTable( JsonNode file ) throws Exception {
    return toTable( file, StudioParams.none() );
  }

  /** The analysis with a viewer's own prompt choices (CWBA-408), checked against what it asks and the user may see. */
  public TableData toTable( JsonNode file, JsonNode choices ) throws Exception {
    StudioParams checked;
    try ( OlapConnection con = connect( Json.required( file, "catalog" ) ) ) {
      checked = ViewerChoices.check( file, choices, con );
    }
    return toTable( file, checked );
  }

  /** A connection with the current user's roles. */
  protected OlapConnection connect( String catalog ) throws Exception {
    IOlapService olap = PentahoSystem.get( IOlapService.class, "IOlapService", PentahoSessionHolder.getSession() );
    if ( olap == null ) {
      olap = PentahoSystem.get( IOlapService.class );
    }
    return olap.getConnection( catalog, PentahoSessionHolder.getSession() );
  }

  // ------------------------------------------------------------------ analysis
  public TableData toTable( JsonNode f, StudioParams params ) throws Exception {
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
    t.subtitle = Formats.filterText( exec, params );
    t.view = Json.text( f, "view", "table" );
    t.labelColumns = rowLevels.size();
    String catalog = Json.required( f, "catalog" );
    try ( OlapConnection con = connect( catalog );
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
        Map<String, Object[]> byKey = totals( con, totalsMdx );
        if ( byKey == null ) {
          t.subtitle = ( t.subtitle == null || t.subtitle.isBlank() ? "" : t.subtitle + "  ·  " ) + "The grand total couldn't be worked out";
        } else {
          List<String> cells = new ArrayList<>();
          List<Object> raw = new ArrayList<>();
          for ( int i = 0; i < rowLevels.size(); i++ ) {
            cells.add( i == 0 ? "Grand total" : "" );
            raw.add( i == 0 ? "Grand total" : "" );
          }
          for ( String k : colKeys ) {
            Object[] cell = byKey.get( k );
            Object v = cell == null ? null : cell[ 0 ];
            cells.add( v == null ? "" : (String) cell[ 1 ] );
            raw.add( v instanceof Number ? ( (Number) v ).doubleValue() : null );
          }
          t.addRow( TableData.RowKind.TOTAL, cells, raw );
        }
      }
    }
    return t;
  }

  /**
   * The grand total query's values and their texts, by the members of each column; null when the cube can't answer it.
   * A report without its total is still worth sending, so that isn't an error (CWBA-409).
   */
  static Map<String, Object[]> totals( OlapConnection con, String mdx ) {
    try ( OlapStatement st = con.createStatement() ) {
      CellSet cs = st.executeOlapQuery( mdx );
      Map<String, Object[]> out = new HashMap<>();
      CellSetAxis cols = cs.getAxes().get( 0 );
      for ( int c = 0; c < cols.getPositionCount(); c++ ) {
        StringBuilder key = new StringBuilder();
        for ( Member m : cols.getPositions().get( c ).getMembers() ) {
          key.append( m.getUniqueName() ).append( '|' );
        }
        Cell cell = cs.getCell( c );
        Object v = cell.isNull() || cell.isError() ? null : cell.getValue();
        out.put( key.toString(), new Object[] { v, v == null ? null : cell.getFormattedValue() } );
      }
      return out;
    } catch ( Exception e ) {
      LOG.warn( "The grand total query failed; the report goes out without it", e );
      return null;
    }
  }
}
