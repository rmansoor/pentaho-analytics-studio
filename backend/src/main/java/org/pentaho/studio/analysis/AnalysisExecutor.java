package org.pentaho.studio.analysis;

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

  public TableData toTable( JsonNode file ) throws Exception {
    return toTable( file, StudioParams.none() );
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
}
