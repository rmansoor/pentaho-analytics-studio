/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.analysis;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.olap4j.OlapConnection;
import org.olap4j.OlapException;
import org.olap4j.mdx.IdentifierNode;
import org.olap4j.metadata.Cube;
import org.olap4j.metadata.Member;
import org.pentaho.studio.render.StudioParams;
import org.pentaho.studio.util.Json;

import java.util.Iterator;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The choices a viewer made for an analysis's "Ask viewers" filters, as the browser sends them with an export
 * (CWBA-408): {@code {"<filter id>": [{"u": "[Markets].[APAC]"}]}}, an empty list for All.
 *
 * <p>They are input like any other. A choice counts only for a filter the author marked "Ask viewers", and only with
 * members of that filter's level that this user's connection can see. Anything else is refused; the saved choice never
 * stands in for it, since the output would then look like an answer to the viewer's question.</p>
 */
final class ViewerChoices {
  private static final Pattern MEMBER = Pattern.compile( "\\[(?:[^\\]]|\\]\\])+\\](?:\\.&?\\[(?:[^\\]]|\\]\\])+\\])+" );

  private ViewerChoices() {
  }

  static StudioParams check( JsonNode file, JsonNode choices, OlapConnection con ) throws OlapException {
    if ( choices == null || choices.isMissingNode() || choices.isNull() ) {
      return StudioParams.none();
    }
    if ( !choices.isObject() ) {
      throw new Json.BadRequest( ServerTexts.text( "choices.unreadable" ) );
    }
    ObjectNode checked = Json.MAPPER.createObjectNode();
    for ( Iterator<Map.Entry<String, JsonNode>> it = choices.fields(); it.hasNext(); ) {
      Map.Entry<String, JsonNode> choice = it.next();
      JsonNode filter = byName( file.path( "filters" ), "id", choice.getKey() );
      if ( filter == null || !"members".equals( filter.path( "kind" ).asText() ) || !filter.path( "prompt" ).isObject() ) {
        throw new Json.BadRequest( ServerTexts.text( "choices.notAsked" ) );
      }
      String label = Json.text( filter.path( "prompt" ), "label", Json.text( filter, "caption", choice.getKey() ) );
      JsonNode saved = byName( file.path( "exec" ).path( "params" ), "name", choice.getKey() );
      if ( !choice.getValue().isArray() ) {
        throw new Json.BadRequest( ServerTexts.text( "choices.oneUnreadable", label ) );
      }
      if ( choice.getValue().isEmpty() ) {
        // All: the browser leaves the filter out of the query, as it does on screen
        if ( saved != null ) {
          throw new Json.BadRequest( ServerTexts.text( "choices.allButFiltered", label ) );
        }
        continue;
      }
      if ( choice.getValue().size() > 1 && !filter.path( "prompt" ).path( "multi" ).asBoolean( false ) ) {
        throw new Json.BadRequest( ServerTexts.text( "choices.oneValue", label ) );
      }
      String level = filter.path( "level" ).asText();
      if ( saved == null || !level.equals( saved.path( "level" ).asText() ) || !filter.path( "hierarchy" ).asText().equals( saved.path( "hierarchy" ).asText() ) ) {
        throw new Json.BadRequest( ServerTexts.text( "choices.notFiltered", label ) );
      }
      ArrayNode members = checked.putArray( choice.getKey() );
      for ( JsonNode v : choice.getValue() ) {
        Member m = member( con, Json.required( file, "cube" ), Json.text( v, "u", "" ) );
        if ( m == null || !level.equals( m.getLevel().getUniqueName() ) ) {
          throw new Json.BadRequest( ServerTexts.text( "choices.unavailable", label ) );
        }
        // the cube's own name and caption, not the ones sent
        members.addObject().put( "u", m.getUniqueName() ).put( "c", m.getCaption() );
      }
    }
    return StudioParams.fromJson( checked );
  }

  private static Member member( OlapConnection con, String cubeName, String name ) throws OlapException {
    Cube cube = con.getOlapSchema().getCubes().get( cubeName );
    if ( cube == null || !MEMBER.matcher( name ).matches() ) {
      return null;
    }
    try {
      return cube.lookupMember( IdentifierNode.parseIdentifier( name ).getSegmentList() );
    } catch ( OlapException | RuntimeException e ) {
      return null; // Mondrian throws for some names it can't find; to the viewer that is the same answer
    }
  }

  private static JsonNode byName( JsonNode list, String key, String name ) {
    for ( JsonNode n : list ) {
      if ( name.equals( n.path( key ).asText( null ) ) ) {
        return n;
      }
    }
    return null;
  }
}
