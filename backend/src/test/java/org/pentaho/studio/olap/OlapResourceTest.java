package org.pentaho.studio.olap;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OlapResourceTest {
  @Test
  void retriesOnlyMondriansIterationLimitFailure() {
    assertTrue( OlapResource.isTransient( new RuntimeException( "wrapped",
      new IllegalStateException( "Mondrian Error:Internal error: Query required more than 12 iterations" ) ) ) );
    assertFalse( OlapResource.isTransient( new RuntimeException( "Mondrian Error:MDX object '[Markets].[Nowhere]' not found in cube" ) ) );
    assertFalse( OlapResource.isTransient( new RuntimeException( (String) null ) ) );
  }
}
