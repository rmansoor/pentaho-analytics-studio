/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.analysis;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A query Mondrian stopped at one of its result limits (CWBA-1226): the view combines too many values. The page gets a
 * sentence and a code it can say in the user's language, never the engine's text.
 */
public final class QueryLimits {

  /** The code the page reads. */
  public static final String CODE = "too-many-values";

  /** HTTP status of the answer: the request was understood but asks for more than the server computes. */
  public static final int STATUS = 422;

  private static final String LIMIT_EXCEPTION = "mondrian.olap.ResourceLimitExceededException";

  /** Mondrian's limit messages whose first number is the size the query asked for (in any locale's digit grouping). */
  private static final Pattern SIZED = Pattern.compile(
    "(?:Size of CrossJoin result|Total number of Members in result) \\(([0-9][0-9.,\\s\\u00a0\\u202f']*)\\) exceeded limit" );

  private static final Pattern UNSIZED = Pattern.compile(
    "Number of members to be read exceeded limit|Number of cell results to be read exceeded limit" );

  private QueryLimits() {
  }

  /** A limit that stopped a query: the size it asked for, when Mondrian says it. */
  public record Exceeded( Long size ) {

    /** The answer's body: an English sentence, the code and the size. */
    public Map<String, Object> body() {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put( "error", "This view combines too many values" + ( size == null ? "" : " (about " + String.format(
        java.util.Locale.ROOT, "%,d", size ) + ")" ) + ". Add a filter or move a field to Filters." );
      m.put( "code", CODE );
      if ( size != null ) {
        m.put( "size", size );
      }
      return m;
    }

    /** {@link #body()} as JSON text. */
    public String json() {
      try {
        return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString( body() );
      } catch ( com.fasterxml.jackson.core.JsonProcessingException e ) {
        throw new IllegalStateException( e );
      }
    }
  }

  /** The limit that stopped this failure, if a Mondrian result limit did. */
  public static Optional<Exceeded> of( Throwable failure ) {
    boolean limit = false;
    String text = null;
    for ( Throwable t = failure; t != null; t = t.getCause() == t ? null : t.getCause() ) {
      limit |= LIMIT_EXCEPTION.equals( t.getClass().getName() );
      String m = t.getMessage();
      if ( m != null && ( SIZED.matcher( m ).find() || UNSIZED.matcher( m ).find() ) ) {
        text = m;
      }
    }
    if ( text == null && !limit ) {
      return Optional.empty();
    }
    return Optional.of( new Exceeded( text == null ? null : size( text ) ) );
  }

  private static Long size( String message ) {
    Matcher m = SIZED.matcher( message );
    if ( !m.find() ) {
      return null;
    }
    String digits = m.group( 1 ).replaceAll( "[^0-9]", "" );
    if ( digits.isEmpty() || digits.length() > 18 ) {
      return null;
    }
    return Long.parseLong( digits );
  }
}
