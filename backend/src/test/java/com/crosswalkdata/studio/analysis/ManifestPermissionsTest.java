/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

/**
 * The permissions Analytics Studio declares and what they guard (CWBA-1116). The server's reader (helix-plugin-core)
 * isn't on this build's class path, so this checks the rules it would refuse on: every guard names a declared
 * permission, labels in the five languages, actions that fit the kind of item.
 */
class ManifestPermissionsTest {

  static final String USE = "analysis.use";
  static final String DESIGN = "analysis.design";
  static final String API = "/plugin/analytics-studio/api";

  static JsonNode manifest() throws Exception {
    return new ObjectMapper().readTree( Files.readString( Path.of( "..", "helix-plugin.json" ) ) );
  }

  static JsonNode item( JsonNode m, String kind, String key, String id ) {
    for ( JsonNode n : m.path( "provides" ).path( kind ) ) {
      if ( id.equals( n.path( key ).asText() ) ) {
        return n;
      }
    }
    throw new AssertionError( kind + " has no " + id );
  }

  static Map<String, String> guards( JsonNode n ) {
    Map<String, String> out = new java.util.TreeMap<>();
    n.path( "guards" ).fields().forEachRemaining( e -> out.put( e.getKey(), e.getValue().asText() ) );
    return out;
  }

  @Test
  void declaresUseAndDesignInFiveLanguages() throws Exception {
    JsonNode m = manifest();
    List<String> ids = new java.util.ArrayList<>();
    for ( JsonNode p : m.path( "permissions" ) ) {
      ids.add( p.path( "id" ).asText() );
      for ( String field : List.of( "labels", "descriptions" ) ) {
        Set<String> langs = new HashSet<>();
        p.path( field ).fieldNames().forEachRemaining( langs::add );
        assertEquals( Set.of( "de", "es", "fr", "zh-CN" ), langs, p.path( "id" ).asText() + " " + field );
      }
      p.path( "labels" ).forEach( l -> assertTrue( l.asText().length() <= 80 ) );
      assertTrue( p.path( "name" ).asText().length() <= 80 );
    }
    assertEquals( List.of( USE, DESIGN ), ids );
  }

  @Test
  void bothKeepTheAccessPeopleHadToAnalyses() throws Exception {
    // analyses were usable before these permissions existed: on an upgrade, the roles that could use content get them
    for ( JsonNode p : manifest().path( "permissions" ) ) {
      assertTrue( p.path( "keepAccess" ).asBoolean( false ), p.path( "id" ).asText() );
    }
  }

  @Test
  void everyGuardNamesADeclaredPermissionAndFitsItsKind() throws Exception {
    JsonNode m = manifest();
    Set<String> declared = new HashSet<>();
    m.path( "permissions" ).forEach( p -> declared.add( p.path( "id" ).asText() ) );
    Map<String, Set<String>> actions = Map.of( "contentTypes", Set.of( "view", "run", "edit" ), "newItems",
      Set.of( "edit" ), "restPaths", Set.of( "view", "run", "edit" ) );
    actions.forEach( ( kind, allowed ) -> m.path( "provides" ).path( kind ).forEach( n -> {
      guards( n ).forEach( ( action, permission ) -> {
        assertTrue( allowed.contains( action ), kind + " can't be guarded for " + action );
        assertTrue( declared.contains( permission ), permission + " isn't declared" );
      } );
      n.path( "methods" ).forEach( a -> assertTrue( n.path( "guards" ).has( a.asText() ) || "view".equals( a.asText() ),
        kind + " maps a method to an action it has no guard for" ) );
    } ) );
  }

  @Test
  void viewersQueryAndExportAndOnlyDesignersSave() throws Exception {
    JsonNode m = manifest();
    assertEquals( Map.of( "view", USE, "run", USE, "edit", DESIGN ), guards( item( m, "contentTypes", "id", "xview" ) ) );
    // GET needs use, every other method design: saving is a PUT to /file
    assertEquals( Map.of( "view", USE, "edit", DESIGN ), guards( item( m, "restPaths", "path", API ) ) );
    assertTrue( item( m, "restPaths", "path", API ).path( "methods" ).isMissingNode() );
    // running a query or a drill-through is a POST that only reads
    JsonNode olap = item( m, "restPaths", "path", API + "/olap" );
    assertEquals( Map.of( "view", USE ), guards( olap ) );
    assertEquals( "view", olap.path( "methods" ).path( "POST" ).asText() );
    // an export is a POST that runs
    JsonNode export = item( m, "restPaths", "path", API + "/export" );
    assertEquals( "run", export.path( "methods" ).path( "POST" ).asText() );
    assertEquals( USE, guards( export ).get( "run" ) );
  }

  @Test
  void theNewItemNeedsDesignAndMatchesTheOverlay() throws Exception {
    assertEquals( Map.of( "edit", DESIGN ), guards( item( manifest(), "newItems", "id", "studio-new-analysis" ) ) );
    String overlay = Files.readString( Path.of( "..", "plugin", "plugin.xml" ) );
    assertTrue( overlay.contains( "helix-item=\"studio-new-analysis\"" ), "plugin.xml's New item has the helix-item id" );
  }
}
