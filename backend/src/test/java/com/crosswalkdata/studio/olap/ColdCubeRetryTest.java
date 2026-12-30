/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.olap;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColdCubeRetryTest {
  private static final RuntimeException COLD = new RuntimeException( "mondrian.olap.MondrianException: Mondrian Error:Query required more than 12 iterations" );

  private final List<Long> waits = new ArrayList<>();
  private final ColdCubeRetry retry = new ColdCubeRetry( new long[] { 100, 400, 1000 }, waits::add, OlapResource::isTransient );

  /** A query that fails cold {@code failures} times, then answers. */
  private static java.util.concurrent.Callable<String> coldFor( int failures, AtomicInteger calls ) {
    return () -> {
      if ( calls.incrementAndGet() <= failures ) {
        throw COLD;
      }
      return "cells";
    };
  }

  @Test
  void aWarmQueryRunsOnceWithoutWaiting() throws Exception {
    AtomicInteger calls = new AtomicInteger();
    assertEquals( "cells", retry.run( "SteelWheels", coldFor( 0, calls ) ) );
    assertEquals( 1, calls.get() );
    assertTrue( waits.isEmpty() );
  }

  @Test
  void aColdFailureIsRetriedWithGrowingWaitsUntilItAnswers() throws Exception {
    AtomicInteger calls = new AtomicInteger();
    assertEquals( "cells", retry.run( "SteelWheels", coldFor( 2, calls ) ) );
    assertEquals( 3, calls.get() );
    assertEquals( 2, waits.size() );
    assertTrue( waits.get( 0 ) >= 100 && waits.get( 0 ) <= 125, "first wait, with up to 25% jitter: " + waits );
    assertTrue( waits.get( 1 ) >= 400 && waits.get( 1 ) <= 500, "second wait: " + waits );
  }

  @Test
  void givesUpAfterTheLastRetryWithTheLastError() {
    AtomicInteger calls = new AtomicInteger();
    assertSame( COLD, assertThrows( RuntimeException.class, () -> retry.run( "SteelWheels", coldFor( 99, calls ) ) ) );
    assertEquals( 4, calls.get(), "the first try and three retries" );
  }

  @Test
  void otherFailuresAreNotRetried() {
    AtomicInteger calls = new AtomicInteger();
    IllegalStateException bad = new IllegalStateException( "MDX syntax error" );
    assertSame( bad, assertThrows( IllegalStateException.class, () -> retry.run( "SteelWheels", () -> {
      calls.incrementAndGet();
      throw bad;
    } ) ) );
    assertEquals( 1, calls.get() );
    assertTrue( waits.isEmpty() );
  }

  @Test
  void aDifferentFailureOnRetryStopsRetrying() {
    AtomicInteger calls = new AtomicInteger();
    IllegalStateException denied = new IllegalStateException( "Access denied to cube" );
    assertSame( denied, assertThrows( IllegalStateException.class, () -> retry.run( "SteelWheels", () -> {
      if ( calls.incrementAndGet() == 1 ) {
        throw COLD;
      }
      throw denied;
    } ) ) );
    assertEquals( 2, calls.get() );
  }

  @Test
  void retriesOnTheSameCatalogTakeTurns() throws Exception {
    ColdCubeRetry noWait = new ColdCubeRetry( new long[] { 0, 0, 0 }, ms -> { }, OlapResource::isTransient );
    AtomicInteger running = new AtomicInteger();
    AtomicInteger most = new AtomicInteger();
    CountDownLatch allFailed = new CountDownLatch( 6 );
    ExecutorService pool = Executors.newFixedThreadPool( 6 );
    try {
      List<Future<String>> results = new ArrayList<>();
      for ( int i = 0; i < 6; i++ ) {
        AtomicInteger calls = new AtomicInteger();
        results.add( pool.submit( () -> noWait.run( "SteelWheels", () -> {
          if ( calls.incrementAndGet() == 1 ) {
            // every widget's first try fails together, as on a cold cube
            allFailed.countDown();
            allFailed.await( 5, TimeUnit.SECONDS );
            throw COLD;
          }
          most.accumulateAndGet( running.incrementAndGet(), Math::max );
          Thread.sleep( 20 );
          running.decrementAndGet();
          return "cells";
        } ) ) );
      }
      for ( Future<String> f : results ) {
        assertEquals( "cells", f.get( 10, TimeUnit.SECONDS ) );
      }
      assertEquals( 1, most.get(), "retries for one catalog ran one at a time" );
    } finally {
      pool.shutdownNow();
    }
  }
}
