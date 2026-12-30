/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.olap;

import org.junit.jupiter.api.Test;
import org.olap4j.OlapException;
import org.pentaho.platform.api.engine.IPentahoSession;
import org.pentaho.platform.plugin.action.olap.IOlapService;
import org.pentaho.platform.plugin.action.olap.IOlapServiceException;
import org.pentaho.studio.common.NoDataAccess;

import java.lang.reflect.Proxy;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A catalog or cube the user may not use and one that isn't there get the same answer (CWBA-472). */
class CatalogAccessTest {
  /** A service that lists {@code catalogs} for the user and fails every connection with {@code failure}. */
  private static OlapResource on( IOlapServiceException failure, String... catalogs ) {
    return new OlapResource() {
      @Override
      protected IOlapService olap() {
        return (IOlapService) Proxy.newProxyInstance( getClass().getClassLoader(), new Class<?>[] { IOlapService.class }, ( p, m, a ) -> {
          if ( "getCatalogNames".equals( m.getName() ) ) {
            return List.of( catalogs );
          }
          throw failure;
        } );
      }

      @Override
      protected IPentahoSession session() {
        return null;
      }
    };
  }

  @Test
  void theAnswerDoesntTellWhetherTheCatalogExists() {
    OlapResource denied = on( new IOlapServiceException( "ERROR_0003_INSUFFICIENT_PERMISSION", IOlapServiceException.Reason.ACCESS_DENIED ) );
    OlapResource missing = on( new IOlapServiceException( "ERROR_0015 - catalog HR not found" ), "SteelWheels" );
    // what closing the data source itself gives: the service still lists the catalog, and Mondrian can't read its schema
    OlapResource closed = on( new IOlapServiceException( new RuntimeException( "Mondrian Error:Internal error: Virtual file is not readable: mondrian:/HR" ) ), "HR", "SteelWheels" );
    String said = assertThrows( NoDataAccess.class, () -> denied.connect( "HR" ) ).getMessage();
    assertEquals( said, assertThrows( NoDataAccess.class, () -> missing.connect( "HR" ) ).getMessage() );
    assertEquals( said, assertThrows( NoDataAccess.class, () -> closed.connect( "HR" ) ).getMessage() );
    assertTrue( said.contains( "HR" ) );
  }

  @Test
  void anotherFailureStaysWhatItIs() {
    IOlapServiceException down = new IOlapServiceException( "the database doesn't answer" );
    assertSame( down, assertThrows( IOlapServiceException.class, () -> on( down, "SteelWheels" ).connect( "SteelWheels" ) ) );
  }

  @Test
  void aQueryOnACubeThatIsHiddenOrNotThereIsRefusedTheSameWay() {
    Exception notFound = new OlapException( "mondrian gave exception while parsing query", new RuntimeException( "Mondrian Error:MDX cube 'HR' not found" ) );
    assertEquals( new NoDataAccess( "HR" ).getMessage(), OlapResource.orNoAccess( notFound ).getMessage() );
    Exception other = new OlapException( "Mondrian Error:MDX object '[Markets].[Nowhere]' not found in cube 'Sales'" );
    assertSame( other, OlapResource.orNoAccess( other ) );
  }
}
