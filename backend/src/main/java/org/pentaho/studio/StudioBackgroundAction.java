package org.pentaho.studio;

import com.fasterxml.jackson.databind.JsonNode;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.pentaho.platform.api.action.IStreamProcessingAction;
import org.pentaho.platform.api.action.IStreamingAction;
import org.pentaho.platform.api.action.IVarArgsAction;
import org.pentaho.studio.render.StudioExecutor;
import org.pentaho.studio.render.TableData;
import org.pentaho.studio.render.TableRenderer;
import org.pentaho.studio.util.Json;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Scheduler / "Run in background" action for .xview and .xtable (beans xview.backgroundExecution,
 * xtable.backgroundExecution). The scheduler streams the saved file in and the rendered output out;
 * the output format is PDF unless the file's options.scheduleFormat (or a job parameter
 * "outputFormat") says "csv".
 */
public class StudioBackgroundAction implements IStreamingAction, IStreamProcessingAction, IVarArgsAction {
  private static final Log LOG = LogFactory.getLog( StudioBackgroundAction.class );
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
      Object p = varArgs.get( "outputFormat" );
      String f = p != null ? String.valueOf( p ) : null;
      if ( f == null ) {
        try {
          f = Json.text( file().path( "options" ), "scheduleFormat", null );
        } catch ( Exception ignore ) {
          // fall through to pdf
        }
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
    TableData t = new StudioExecutor().toTable( f );
    if ( "csv".equals( format() ) ) {
      TableRenderer.csv( t, out );
    } else {
      TableRenderer.pdf( t, out );
    }
    out.flush();
    ok = true;
    LOG.info( "Analytics Studio: rendered '" + t.title + "' as " + format() + " (" + t.rows.size() + " rows)" );
  }

  @Override
  public boolean isExecutionSuccessful() {
    return ok;
  }
}
