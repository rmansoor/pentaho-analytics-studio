package org.pentaho.studio;

import com.fasterxml.jackson.databind.JsonNode;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.pentaho.platform.api.action.IStreamProcessingAction;
import org.pentaho.platform.api.action.IStreamingAction;
import org.pentaho.platform.api.action.IVarArgsAction;
import org.pentaho.studio.render.AlertRule;
import org.pentaho.studio.render.ChartImages;
import org.pentaho.studio.render.DashboardRenderer;
import org.pentaho.studio.render.StudioExecutor;
import org.pentaho.studio.render.StudioParams;
import org.pentaho.studio.render.TableData;
import org.pentaho.studio.render.TableRenderer;
import org.pentaho.studio.util.Json;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Scheduler / "Run in background" action for .xview, .xtable and .xboard (beans
 * {@code <ext>.backgroundExecution}). The scheduler streams the saved file in and the rendered output
 * out. Analyses and reports render as PDF unless the file's options.scheduleFormat (or job parameter
 * "outputFormat") says "csv"; dashboards always render as PDF.
 *
 * <p>Job parameters read here:</p>
 * <ul>
 *   <li>{@code studioParams}: JSON parameter values for this schedule (see {@link StudioParams}).</li>
 *   <li>{@code studioAlert}: JSON alert rule (see {@link AlertRule}). When the condition does not
 *   hold, nothing is delivered: the action writes no bytes (the scheduler deletes empty output files)
 *   and removes the email recipients from the parameter map the scheduler's email step reads.</li>
 * </ul>
 */
public class StudioBackgroundAction implements IStreamingAction, IStreamProcessingAction, IVarArgsAction {
  private static final Log LOG = LogFactory.getLog( StudioBackgroundAction.class );
  static final String[] EMAIL_KEYS = { "_SCH_EMAIL_TO", "_SCH_EMAIL_CC", "_SCH_EMAIL_BCC" };
  private InputStream in;
  private OutputStream out;
  private Map<String, Object> varArgs = new HashMap<>();
  private String format;
  private JsonNode file;
  private boolean ok;

  @Override
  public void setInputStream( InputStream inputStream ) {
    this.in = inputStream;
  }

  @Override
  public void setOutputStream( OutputStream outputStream ) {
    this.out = outputStream;
  }

  @Override
  public void setVarArgs( Map<String, Object> args ) {
    // Keep the scheduler's own map (not a copy): its email step reads the same instance after execute().
    this.varArgs = args == null ? new HashMap<>() : args;
  }

  private JsonNode file() throws Exception {
    if ( file == null && in != null ) {
      file = Json.parse( new String( in.readAllBytes(), StandardCharsets.UTF_8 ) );
    }
    return file;
  }

  private String format() {
    if ( format == null ) {
      String f = null;
      try {
        if ( "dashboard".equals( Json.text( file(), "kind", "" ) ) ) {
          return format = "pdf";
        }
        Object p = varArgs.get( "outputFormat" );
        f = p != null ? String.valueOf( p ) : Json.text( file().path( "options" ), "scheduleFormat", null );
      } catch ( Exception ignore ) {
        // fall through to pdf
      }
      format = "csv".equalsIgnoreCase( f ) ? "csv" : "pdf";
    }
    return format;
  }

  @Override
  public String getMimeType( String streamProperty ) {
    return "csv".equals( format() ) ? "text/csv" : "application/pdf";
  }

  @Override
  public void execute() throws Exception {
    JsonNode f = file();
    if ( f == null ) {
      throw new IllegalStateException( "No input file was provided to the Analytics Studio action" );
    }
    if ( out == null ) {
      throw new IllegalStateException( "No output stream was provided to the Analytics Studio action" );
    }
    StudioParams params = StudioParams.parse( varArgs.get( StudioParams.JOB_PARAM ) );
    String title = Json.text( f, "title", "document" );

    if ( "dashboard".equals( Json.text( f, "kind", "" ) ) ) {
      new DashboardRenderer().pdf( f, params, out );
      out.flush();
      ok = true;
      LOG.info( "Analytics Studio: rendered dashboard '" + title + "' as pdf" );
      return;
    }

    TableData t = new StudioExecutor().toTable( f, params );
    AlertRule alert = AlertRule.parse( varArgs.get( AlertRule.JOB_PARAM ) );
    if ( alert != null ) {
      AlertRule.Outcome o = alert.evaluate( t );
      if ( !o.triggered ) {
        suppressDelivery();
        ok = true;
        LOG.info( "Analytics Studio: alert on '" + title + "' not triggered (" + o.summary + "); nothing delivered" );
        return;
      }
      t.subtitle = "Alert: " + o.summary + ( t.subtitle == null || t.subtitle.isBlank() ? "" : "  ·  " + t.subtitle );
      Object msg = varArgs.get( "_SCH_EMAIL_MESSAGE" );
      varArgs.put( "_SCH_EMAIL_MESSAGE", "Alert: " + o.summary + ( msg == null || String.valueOf( msg ).isBlank() ? "" : "\n\n" + msg ) );
      LOG.info( "Analytics Studio: alert on '" + title + "' triggered (" + o.summary + ")" );
    }
    if ( "csv".equals( format() ) ) {
      TableRenderer.csv( t, out );
    } else {
      if ( ChartImages.supports( t.view ) ) {
        try {
          t.chartPng = ChartImages.png( t, 900, 420 );
        } catch ( Exception | LinkageError e ) {
          LOG.warn( "Analytics Studio: chart for '" + title + "' could not be drawn; table only", e );
        }
      }
      TableRenderer.pdf( t, out );
    }
    out.flush();
    ok = true;
    LOG.info( "Analytics Studio: rendered '" + t.title + "' as " + format() + " (" + t.rows.size() + " rows)" );
  }

  /** No output bytes (the scheduler then deletes the empty file) and no email recipients. */
  void suppressDelivery() {
    for ( String k : EMAIL_KEYS ) {
      varArgs.remove( k );
    }
  }

  /** For tests. */
  Map<String, Object> varArgs() {
    return varArgs;
  }

  @Override
  public boolean isExecutionSuccessful() {
    return ok;
  }
}
