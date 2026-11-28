package org.pentaho.studio;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.pentaho.studio.render.StudioExecutor;
import org.pentaho.studio.render.TableData;
import org.pentaho.studio.render.TableRenderer;
import org.pentaho.studio.util.Json;

import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Server-rendered exports: POST /pentaho/plugin/analytics-studio/api/export/{pdf|csv}
 * Body: {"file": <the .xview/.xtable document incl. exec snapshot>, "chartPng": "<base64, optional>"}
 */
@Path( "/analytics-studio/api/export" )
public class ExportResource {
  private static final Log LOG = LogFactory.getLog( ExportResource.class );

  @POST
  @Path( "/{format}" )
  @Consumes( MediaType.APPLICATION_JSON )
  public Response export( @PathParam( "format" ) String format, String body ) {
    try {
      if ( !"pdf".equals( format ) && !"csv".equals( format ) ) {
        return Json.error( 400, "Format must be pdf or csv" );
      }
      JsonNode req = Json.parse( body );
      TableData t = new StudioExecutor().toTable( req.path( "file" ) );
      String png = Json.text( req, "chartPng", null );
      if ( png != null && !png.isBlank() && "pdf".equals( format ) ) {
        String b64 = png.contains( "," ) ? png.substring( png.indexOf( ',' ) + 1 ) : png;
        byte[] bytes = Base64.getDecoder().decode( b64 );
        if ( bytes.length > 12 * 1024 * 1024 ) {
          return Json.error( 400, "Chart image too large" );
        }
        t.chartPng = bytes;
      }
      ByteArrayOutputStream buf = new ByteArrayOutputStream();
      if ( "pdf".equals( format ) ) {
        TableRenderer.pdf( t, buf );
      } else {
        TableRenderer.csv( t, buf );
      }
      String name = URLEncoder.encode( ( t.title == null || t.title.isBlank() ? "export" : t.title ) + "." + format,
        StandardCharsets.UTF_8 ).replace( "+", "%20" );
      byte[] bytes = buf.toByteArray();
      return Response.ok( (StreamingOutput) os -> os.write( bytes ),
          "pdf".equals( format ) ? "application/pdf" : "text/csv; charset=UTF-8" )
        .header( "Content-Disposition", "attachment; filename*=UTF-8''" + name )
        .header( "Cache-Control", "no-store" ).build();
    } catch ( Json.BadRequest e ) {
      return Json.error( 400, e.getMessage() );
    } catch ( SecurityException e ) {
      return Json.error( 403, e.getMessage() );
    } catch ( Exception e ) {
      LOG.warn( "export failed", e );
      return Json.error( 500, e.getMessage() );
    }
  }
}
