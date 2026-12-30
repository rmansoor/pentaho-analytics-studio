/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.olap;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Predicate;

/**
 * Retries an MDX query that failed with a transient Mondrian error (CWBA-188).
 *
 * <p>Right after a server start, when a dashboard's widgets query a cold cube at once, Mondrian can give up with
 * "Query required more than N iterations" while its caches load. The same query succeeds once the other loads have
 * finished. One immediate retry (CWBA-140) wasn't enough, because those loads were still running. So a failed query
 * waits and tries again, up to {@link #DELAYS_MS}{@code .length} times, with a growing, slightly random wait. Retries
 * for the same catalog take turns, so they don't pile onto Mondrian a second time. Queries are read-only, so retrying
 * is safe.</p>
 */
final class ColdCubeRetry {
  private static final Log LOG = LogFactory.getLog( ColdCubeRetry.class );

  /** Waits before each retry, in ms (about 4 s in all, before jitter). */
  static final long[] DELAYS_MS = { 300, 1000, 2500 };

  /** Waits between tries; replaced in tests. */
  interface Sleeper {
    void sleep( long ms ) throws InterruptedException;
  }

  private final long[] delays;
  private final Sleeper sleeper;
  private final Predicate<Throwable> transientError;
  private final ConcurrentHashMap<String, ReentrantLock> turns = new ConcurrentHashMap<>();

  ColdCubeRetry( long[] delays, Sleeper sleeper, Predicate<Throwable> transientError ) {
    this.delays = delays.clone();
    this.sleeper = sleeper;
    this.transientError = transientError;
  }

  /** Runs {@code query} for {@code catalog}, retrying a transient failure; rethrows anything else, or the last one. */
  <T> T run( String catalog, Callable<T> query ) throws Exception {
    try {
      return query.call();
    } catch ( Exception first ) {
      if ( !transientError.test( first ) ) {
        throw first;
      }
      Exception last = first;
      ReentrantLock turn = turns.computeIfAbsent( catalog, c -> new ReentrantLock() );
      for ( int i = 0; i < delays.length; i++ ) {
        sleeper.sleep( jitter( delays[ i ] ) );
        turn.lockInterruptibly();
        try {
          T result = query.call();
          LOG.info( "MDX on " + catalog + " succeeded after " + ( i + 1 ) + " " + ( i == 0 ? "retry" : "retries" )
            + " (transient Mondrian failure: " + OlapResource.rootMessage( first ) + ")" );
          return result;
        } catch ( Exception e ) {
          if ( !transientError.test( e ) ) {
            throw e;
          }
          last = e;
        } finally {
          turn.unlock();
        }
      }
      LOG.warn( "MDX on " + catalog + " still failed after " + delays.length + " retries: "
        + OlapResource.rootMessage( last ) );
      throw last;
    }
  }

  /** {@code ms} plus up to a quarter more, so widgets that failed together don't all retry at the same moment. */
  private static long jitter( long ms ) {
    return ms + ( ms <= 0 ? 0 : ThreadLocalRandom.current().nextLong( ms / 4 + 1 ) );
  }
}
