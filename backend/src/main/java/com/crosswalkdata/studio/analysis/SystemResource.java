/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.analysis;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.pentaho.studio.util.Json;

import java.util.LinkedHashMap;
import java.util.Map;

/** GET /pentaho/plugin/analytics-studio/api/system/status - health + (re)registers the .xview extension. */
@Path( "/analytics-studio/api/system" )
public class SystemResource {
  @GET
  @Path( "/status" )
  @Produces( MediaType.APPLICATION_JSON )
  public Response status() {
    String ext = AnalysisLifecycleListener.EXTENSIONS.ensureRegistered();
    Map<String, Object> m = new LinkedHashMap<>();
    m.put( "plugin", "analytics-studio" );
    m.put( "version", "0.1.0" );
    m.put( "extensions", ext );
    m.put( "extensionsReady", AnalysisLifecycleListener.EXTENSIONS.isReady( ext ) );
    return Json.ok( m );
  }
}
