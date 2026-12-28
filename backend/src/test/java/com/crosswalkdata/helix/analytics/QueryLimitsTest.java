/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.helix.analytics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

/** CWBA-1226: Mondrian's result limits become a code and a size, without the engine's text. */
class QueryLimitsTest {

  /** Stands in for mondrian.olap.ResourceLimitExceededException, which only the server's class path has. */
  static Throwable wrapped( String message ) {
    return new RuntimeException( "mondrian.olap.MondrianException: Mondrian Error:Internal error: Error while executing query",
      new IllegalStateException( "outer", new RuntimeException( "Mondrian Error:" + message ) ) );
  }

  @Test
  void theCrossJoinLimitGivesTheSizeInEveryDigitGrouping() {
    for ( String n : new String[] { "24,129,900,000", "24.129.900.000", "24 129 900 000", "24\u00a0129\u00a0900\u00a0000",
      "24129900000" } ) {
      QueryLimits.Exceeded e = QueryLimits.of( wrapped( "Size of CrossJoin result (" + n + ") exceeded limit (5,000,000)" ) )
        .orElseThrow();
      assertEquals( 24_129_900_000L, e.size(), n );
    }
  }

  @Test
  void theOtherLimitsAreFoundToo() {
    assertEquals( 7_000_000L, QueryLimits.of( wrapped( "Total number of Members in result (7,000,000) exceeded limit "
      + "(5,000,000)" ) ).orElseThrow().size() );
    assertNull( QueryLimits.of( wrapped( "Number of members to be read exceeded limit (5,000,000)" ) ).orElseThrow()
      .size() );
    assertNull( QueryLimits.of( wrapped( "Number of cell results to be read exceeded limit of (5,000,000)" ) )
      .orElseThrow().size() );
  }

  @Test
  void otherFailuresAreLeftAlone() {
    assertTrue( QueryLimits.of( wrapped( "MDX object '[Nope]' not found in cube 'c'" ) ).isEmpty() );
    assertTrue( QueryLimits.of( new RuntimeException( (String) null ) ).isEmpty() );
  }

  @Test
  void theBodyIsASentenceACodeAndASizeNeverTheEnginesText() {
    Map<String, Object> b = QueryLimits.of( wrapped( "Size of CrossJoin result (24,129,900,000) exceeded limit "
      + "(5,000,000)" ) ).orElseThrow().body();
    assertEquals( "This view combines too many values (about 24,129,900,000). Add a filter or move a field to Filters.",
      b.get( "error" ) );
    assertEquals( "too-many-values", b.get( "code" ) );
    assertEquals( 24_129_900_000L, b.get( "size" ) );
    assertFalse( b.toString().contains( "Mondrian" ) );
    Map<String, Object> unsized = new QueryLimits.Exceeded( null ).body();
    assertEquals( "This view combines too many values. Add a filter or move a field to Filters.", unsized.get( "error" ) );
    assertFalse( unsized.containsKey( "size" ) );
    assertEquals( "{\"error\":\"This view combines too many values (about 7). Add a filter or move a field to Filters.\","
      + "\"code\":\"too-many-values\",\"size\":7}", new QueryLimits.Exceeded( 7L ).json() );
  }
}
