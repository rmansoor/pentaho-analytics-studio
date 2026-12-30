/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.analysis;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.olap4j.Cell;
import org.olap4j.CellSet;
import org.olap4j.CellSetAxis;
import org.olap4j.OlapConnection;
import org.olap4j.OlapException;
import org.olap4j.OlapStatement;
import org.olap4j.Position;
import org.olap4j.metadata.Member;
import org.pentaho.studio.mdx.CubeModel;
import org.pentaho.studio.mdx.InvalidSpec;
import org.pentaho.studio.mdx.PivotBuilder;
import org.pentaho.studio.mdx.SavedAnalysis;
import com.crosswalkdata.studio.olap.OlapResource;
import com.crosswalkdata.studio.olap.StyledValue;
import org.pentaho.studio.util.Json;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.pentaho.studio.render.Formats;
import org.pentaho.studio.render.PivotLayout;
import org.pentaho.studio.render.RelativeDates;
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

  // ------------------------------------------------------------------ analysis
  /**
   * A saved file as a schedule runs it: with the query built from its definition now (CWBA-427), so a file saved by an
   * older version needs no new save. When it can't be built, the query in the file runs, with its dates moved; the
   * table says so if its rows can differ from the screen's (CWBA-446).
   */
  public TableData runSaved( JsonNode file, StudioParams params, LocalDate today ) throws Exception {
    JsonNode built = rebuilt( file, today );
    TableData t = toTable( built == null ? file : built, params, today );
    if ( built == null && SavedAnalysis.mayDiffer( file, file.path( "exec" ), List.of() ) ) {
      t.addNotice( SavedAnalysis.MAY_DIFFER );
      t.saveAgain = true;
    }
    return t;
  }

  /** The file with a query built now, or null; the log says why. */
  private JsonNode rebuilt( JsonNode file, LocalDate today ) {
    String title = Json.text( file, "title", "Analysis" );
    try {
      JsonNode cube = describe( Json.text( file, "catalog", "" ), Json.text( file, "cube", "" ) );
      if ( cube == null ) {
        throw new InvalidSpec( ServerTexts.text( "analysis.noCube" ) );
      }
      ObjectNode out = file.deepCopy();
      out.set( "exec", SavedAnalysis.exec( file, new CubeModel( cube ), today ) );
      return out;
    } catch ( InvalidSpec e ) {
      LOG.info( "'" + title + "' runs the query saved in its file, because it couldn't be built again: " + e.getMessage() );
    } catch ( Exception | LinkageError e ) {
      LOG.warn( "'" + title + "' runs the query saved in its file, because it couldn't be built again", e );
    }
    return null;
  }

  /** With the dates as saved: an export from the screen shows what its viewer sees. */
  public TableData toTable( JsonNode f, StudioParams params ) throws Exception {
    return toTable( f, params, null );
  }

  /** Filters relative to today count back from {@code today} (CWBA-407); null keeps the dates as saved. */
  public TableData toTable( JsonNode f, StudioParams params, LocalDate today ) throws Exception {
    RelativeDates.Run run = RelativeDates.run( f, today );
    JsonNode exec = run.exec;
    String mdx = params.applyMdx( Json.text( exec, "mdx", null ), exec.path( "params" ) );
    if ( mdx == null || !mdx.trim().toUpperCase( Locale.ROOT ).matches( "^(WITH|SELECT)[\\s\\S]*" ) ) {
      throw new Json.BadRequest( ServerTexts.text( "analysis.noQuery" ) );
    }
    Map<String, String> measureCaptions = new HashMap<>();
    exec.path( "measureCaptions" ).fields().forEachRemaining( e -> measureCaptions.put( e.getKey(), e.getValue().asText() ) );
    List<String[]> rowLevels = new ArrayList<>(); // {level, hierarchy, caption, "withYear" or ""}
    f.path( "rows" ).forEach( r -> rowLevels.add( new String[] { r.path( "level" ).asText(), r.path( "hierarchy" ).asText(),
      r.path( "caption" ).asText(), r.path( "withYear" ).asBoolean( false ) ? "withYear" : "" } ) );

    TableData t = new TableData();
    t.title = Json.text( f, "title", "Analysis" );
    t.subtitle = Formats.filterText( exec, params );
    t.view = Json.text( f, "view", "table" );
    t.labelColumns = rowLevels.size();
    String catalog = Json.required( f, "catalog" );
    try ( OlapConnection con = connect( catalog );
          OlapStatement st = con.createStatement() ) {
      CellSet cs = execute( st, mdx );
      t.subtitle = withPeriods( t.subtitle, run.periods, con, Json.text( f, "cube", "" ) );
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
                cap = a == null ? "" : rl.length > 3 && "withYear".equals( rl[ 3 ] ) ? withYear( a ) : a.getCaption();
              }
            }
            cells.add( cap );
            raw.add( cap );
          }
        }
        for ( int c = 0; c < cols.getPositionCount(); c++ ) {
          Cell cell = rows == null ? cs.getCell( c ) : cs.getCell( cols.getPositions().get( c ), rows.getPositions().get( r ) );
          Object v = cell.isNull() || cell.isError() ? null : cell.getValue();
          cells.add( v == null ? "" : StyledValue.text( cell.getFormattedValue() ) );
          raw.add( v instanceof Number ? ( (Number) v ).doubleValue() : v );
        }
        t.addRow( TableData.RowKind.DATA, cells, raw );
      }
      String totalsMdx = params.applyMdx( Json.text( exec, "totalsMdx", null ), exec.path( "params" ) );
      if ( totalsMdx != null && rows != null && !rowLevels.isEmpty() ) {
        Map<String, Object[]> byKey = totals( con, totalsMdx );
        if ( byKey == null ) {
          t.addNotice( SavedAnalysis.TOTALS_MISSING );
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
      t.pivot = pivot( t, f, exec, params, con, cs );
    }
    t.paper = Json.text( f.path( "options" ), "paper", null );
    t.orientation = Json.text( f.path( "options" ), "orientation", null );
    return t;
  }

  /**
   * The table as the screen shows it (CWBA-449), or null: then the report has the plain rows, as before. The reader is
   * told when that wasn't to be expected; about an old stored query, {@link SavedAnalysis#mayDiffer} decides.
   */
  private PivotLayout pivot( TableData t, JsonNode f, JsonNode exec, StudioParams params, OlapConnection con, CellSet cs ) {
    try {
      if ( !f.path( "measures" ).isArray() || f.path( "measures" ).isEmpty() || !SavedAnalysis.hasWholeTable( f, exec ) ) {
        return null;
      }
      PivotBuilder.Result data = result( cs );
      JsonNode cube = PivotBuilder.fits( f, data ) ? describe( Json.text( f, "catalog", "" ), Json.text( f, "cube", "" ) ) : null;
      if ( cube == null ) {
        LOG.warn( "The table can't be laid out as on screen: its answer isn't that of its definition, or its cube wasn't found" );
        t.addNotice( SavedAnalysis.PLAIN_ROWS );
        return null;
      }
      List<PivotBuilder.Result> totals = new ArrayList<>();
      for ( JsonNode q : exec.path( "totals" ) ) {
        String mdx = params.applyMdx( Json.text( q, "mdx", null ), exec.path( "params" ) );
        PivotBuilder.Result answer = mdx == null ? null : answer( con, mdx );
        if ( mdx != null && answer == null ) {
          t.addNotice( SavedAnalysis.TOTALS_MISSING );
        }
        totals.add( answer ); // without one its cells stay blank, as on screen
      }
      return PivotBuilder.build( f, new CubeModel( cube ), data, exec.path( "totals" ), totals );
    } catch ( Exception | LinkageError e ) {
      LOG.warn( "The table can't be laid out as on screen; the report has its plain rows", e );
      t.addNotice( SavedAnalysis.PLAIN_ROWS );
      return null;
    }
  }

  /** A totals query's answer; null when it failed. */
  private static PivotBuilder.Result answer( OlapConnection con, String mdx ) {
    try ( OlapStatement st = con.createStatement() ) {
      return result( st.executeOlapQuery( mdx ) );
    } catch ( Exception e ) {
      LOG.warn( "A totals query failed; its cells stay blank", e );
      return null;
    }
  }

  private static PivotBuilder.Result result( CellSet cs ) {
    PivotBuilder.Result out = new PivotBuilder.Result();
    List<Position> cols = cs.getAxes().get( 0 ).getPositions();
    List<Position> rows = cs.getAxes().size() > 1 ? cs.getAxes().get( 1 ).getPositions() : null;
    cols.forEach( p -> out.columns.add( tuple( p ) ) );
    if ( rows != null ) {
      rows.forEach( p -> out.rows.add( tuple( p ) ) );
    }
    for ( int r = 0; r < ( rows == null ? 1 : rows.size() ); r++ ) {
      Double[] values = new Double[ cols.size() ];
      String[] texts = new String[ cols.size() ];
      for ( int c = 0; c < cols.size(); c++ ) {
        Cell cell = rows == null ? cs.getCell( c ) : cs.getCell( cols.get( c ), rows.get( r ) );
        Object v = cell.isNull() || cell.isError() ? null : cell.getValue();
        // the screen reads numbers from JSON, which has no NaN or infinity
        values[ c ] = v instanceof Number && Double.isFinite( ( (Number) v ).doubleValue() ) ? ( (Number) v ).doubleValue() : null;
        texts[ c ] = cell.getFormattedValue();
      }
      out.values.add( values );
      out.texts.add( texts );
    }
    return out;
  }

  private static List<PivotBuilder.Member> tuple( Position p ) {
    List<PivotBuilder.Member> out = new ArrayList<>();
    for ( Member m : p.getMembers() ) {
      out.add( new PivotBuilder.Member( m.getUniqueName(), m.getCaption(), m.getLevel().getUniqueName(), m.getHierarchy().getUniqueName(), m.getDepth() ) );
    }
    return out;
  }

  /** The cube's description, as the current user may see it, or null; replaceable in tests. */
  protected JsonNode describe( String catalog, String cube ) throws Exception {
    return OlapResource.describe( catalog, cube );
  }

  private static CellSet execute( OlapStatement st, String mdx ) throws Exception {
    try {
      return st.executeOlapQuery( mdx );
    } catch ( OlapException e ) {
      throw OlapResource.orNoAccess( e );
    }
  }

  /** The cube, as the current user may see it; replaceable in tests. */
  protected OlapConnection connect( String catalog ) throws Exception {
    return new OlapResource().connect( catalog );
  }

  /** The filter text with the periods each date filter covers: "Month: last 3 (2026 Oct to 2026 Dec)". */
  private static String withPeriods( String text, List<RelativeDates.Period> periods, OlapConnection con, String cube ) {
    String out = text == null ? "" : text;
    int from = 0;
    for ( RelativeDates.Period p : periods ) {
      String names = " (" + names( p, con, cube ) + ")";
      int at = out.indexOf( p.text, from );
      if ( at < 0 ) {
        out += ( out.isBlank() ? "" : "; " ) + p.text;
        at = out.length() - p.text.length();
      }
      from = at + p.text.length() + names.length();
      out = out.substring( 0, at + p.text.length() ) + names + out.substring( at + p.text.length() );
    }
    return out;
  }

  /** The first and last period, as the cube names them. A cube without them gives an empty report, so that is said. */
  private static String names( RelativeDates.Period p, OlapConnection con, String cube ) {
    if ( p.set == null ) {
      return "dates from when it was saved: save it again to update them";
    }
    try ( OlapStatement st = con.createStatement() ) {
      List<Position> found = st.executeOlapQuery( "SELECT {} ON COLUMNS, " + p.set + " ON ROWS FROM [" + cube.replace( "]", "]]" ) + "]" ).getAxes().get( 1 ).getPositions();
      if ( !found.isEmpty() ) {
        String first = name( found.get( 0 ).getMembers().get( 0 ) );
        String last = name( found.get( found.size() - 1 ).getMembers().get( 0 ) );
        return first.equals( last ) ? first : first + " to " + last;
      }
    } catch ( Exception e ) {
      LOG.warn( "Couldn't read the names of the periods " + p.set, e );
      return "counted back from " + p.end;
    }
    return "the cube doesn't have these periods; counted back from " + p.end;
  }

  /**
   * A period's caption with its year when the caption alone lacks one: "May" under [Time].[2005].[QTR2] reads "May 2005",
   * as periodCaption in Studio Dashboards' kpi.ts. A row level asks for it with {@code "withYear": true} (CWBA-850: the
   * KPI tile in a dashboard PDF). Captions that already carry a year, and members with no year above them, stay as they are.
   */
  static String withYear( Member m ) {
    String caption = m.getCaption();
    if ( caption == null || YEAR.matcher( caption ).find() ) {
      return caption == null ? "" : caption;
    }
    java.util.regex.Matcher y = YEAR_NAME.matcher( m.getUniqueName() == null ? "" : m.getUniqueName() );
    return y.find() ? caption + " " + y.group( 1 ) : caption;
  }

  private static final java.util.regex.Pattern YEAR = java.util.regex.Pattern.compile( "\\b\\d{4}\\b" );
  private static final java.util.regex.Pattern YEAR_NAME = java.util.regex.Pattern.compile( "\\[(\\d{4})\\]" );

  /** "2026 QTR4 Dec": a month's own name rarely says its year. */
  private static String name( Member m ) {
    String out = m.getCaption();
    for ( Member a = m.getParentMember(); a != null && !a.isAll(); a = a.getParentMember() ) {
      if ( !out.contains( a.getCaption() ) ) {
        out = a.getCaption() + " " + out;
      }
    }
    return out;
  }

  /**
   * The grand total query's values and their texts, by the members of each column; null when the cube can't answer it.
   * A report without its total is still worth sending, so that isn't an error (CWBA-409).
   */
  static Map<String, Object[]> totals( OlapConnection con, String mdx ) {
    try ( OlapStatement st = con.createStatement() ) {
      CellSet cs = execute( st, mdx );
      Map<String, Object[]> out = new HashMap<>();
      CellSetAxis cols = cs.getAxes().get( 0 );
      for ( int c = 0; c < cols.getPositionCount(); c++ ) {
        StringBuilder key = new StringBuilder();
        for ( Member m : cols.getPositions().get( c ).getMembers() ) {
          key.append( m.getUniqueName() ).append( '|' );
        }
        Cell cell = cs.getCell( c );
        Object v = cell.isNull() || cell.isError() ? null : cell.getValue();
        out.put( key.toString(), new Object[] { v, v == null ? null : StyledValue.text( cell.getFormattedValue() ) } );
      }
      return out;
    } catch ( Exception e ) {
      LOG.warn( "The grand total query failed; the report goes out without it", e );
      return null;
    }
  }
}
