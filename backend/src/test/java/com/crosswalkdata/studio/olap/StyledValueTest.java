/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.olap;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class StyledValueTest {
  @Test
  void splitsMondriansConditionalForm() {
    StyledValue s = StyledValue.of( "|4.7%|style=green" );
    assertEquals( "4.7%", s.text );
    assertEquals( "green", s.style );
    assertEquals( "red", StyledValue.of( "|8.1%|style='red'" ).style );
    assertEquals( "8.1%", StyledValue.of( "|8.1%|arg=x|style=red" ).text );
    assertEquals( "red", StyledValue.of( "|8.1%|arg=x|style=red" ).style );
  }

  @Test
  void leavesOtherValuesAlone() {
    assertEquals( "$1,234", StyledValue.of( "$1,234" ).text );
    assertNull( StyledValue.of( "$1,234" ).style );
    assertEquals( "|", StyledValue.of( "|" ).text );
    assertEquals( "|abc", StyledValue.of( "|abc" ).text );
    assertEquals( "1.5", StyledValue.of( "|1.5|" ).text );
    assertNull( StyledValue.of( "|1.5|" ).style );
    assertNull( StyledValue.of( null ).text );
  }
}
