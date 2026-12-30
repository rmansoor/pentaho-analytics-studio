/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.analysis;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.pentaho.studio.common.ExportSupport;
import org.pentaho.studio.util.Json;

/**
 * Server-rendered exports: POST /pentaho/plugin/analytics-studio/api/export/{pdf|csv}
 * Body: {"file": <.xview document incl. exec snapshot>, "chartPng": "<base64, optional>",
 *  "choices": {"<filter id>": [{"u": "<member>"}]} (optional: the viewer's prompt choices, see {@link ViewerChoices})}
 */
@Path( "/analytics-studio/api/export" )
public class ExportResource {
  private static final Log LOG = LogFactory.getLog( ExportResource.class );

  @POST
  @Path( "/{format}" )
  @Consumes( MediaType.APPLICATION_JSON )
  public Response export( @PathParam( "format" ) String format, String body ) {
    try {
      JsonNode req = Json.parse( body );
      return ExportSupport.respond( new AnalysisExecutor().toTable( req.path( "file" ), req.path( "choices" ) ), format,
        Json.text( req, "chartPng", null ) );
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
