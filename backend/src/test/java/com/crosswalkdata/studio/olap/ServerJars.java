/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.olap;

import java.io.File;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.sql.Driver;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * The server's own Mondrian and libraries (the jars in {@code -Dpentaho.lib}) for the olap tests: one class loader for
 * the whole test run, made once and never closed. The olap4j API stays the test's.
 *
 * <p>One loader, because the JVM keeps what it loads through it: JAX-RS keeps one Jersey runtime for the JVM, and
 * Mondrian its properties and caches. A test class that closed its own loader left later test classes with classes
 * they could no longer load (NoClassDefFoundError), depending on the order the classes ran in.</p>
 */
public final class ServerJars {

  private static ClassLoader loader;
  private static Driver driver;

  private ServerJars() {
  }

  /** The loader, made on first use. */
  public static synchronized ClassLoader loader() throws Exception {
    if ( loader == null ) {
      String lib = System.getProperty( "pentaho.lib" );
      File[] jars = lib == null ? null : new File( lib ).listFiles( f -> f.getName().endsWith( ".jar" ) );
      if ( jars == null || jars.length == 0 ) {
        throw new IllegalStateException( "no jars in pentaho.lib (" + lib + ")" );
      }
      Arrays.sort( jars, Comparator.comparing( File::getName ) ); // the same order on every machine
      List<URL> urls = new ArrayList<>();
      for ( File j : jars ) {
        urls.add( j.toURI().toURL() );
      }
      loader = new URLClassLoader( urls.toArray( new URL[0] ), ServerJars.class.getClassLoader() );
    }
    return loader;
  }

  /** Mondrian's olap4j driver from the server's jars. */
  public static synchronized Driver driver() throws Exception {
    if ( driver == null ) {
      driver = (Driver) Class.forName( "mondrian.olap4j.MondrianOlap4jDriver", true, loader() ).getDeclaredConstructor()
        .newInstance();
    }
    return driver;
  }

  /**
   * Makes the server's jars this thread's context class loader, as on the server, and returns the one it had, for
   * {@link #leave}. Mondrian's schemas, and what they've cached (level sizes, members), are dropped, so a test
   * class starts as it did with a loader of its own, whatever ran before it.
   */
  public static ClassLoader enter() throws Exception {
    ClassLoader before = Thread.currentThread().getContextClassLoader();
    Thread.currentThread().setContextClassLoader( loader() );
    Class<?> pool = Class.forName( "mondrian.rolap.RolapSchemaPool", true, loader() );
    Method clear = pool.getDeclaredMethod( "clear" );
    clear.setAccessible( true );
    clear.invoke( pool.getMethod( "instance" ).invoke( null ) );
    return before;
  }

  public static void leave( ClassLoader before ) {
    Thread.currentThread().setContextClassLoader( before );
  }

  /**
   * Sets one of Mondrian's boolean properties ({@code MondrianProperties.<field>}) and returns what it was. Mondrian
   * reads system properties once, when the shared loader first uses it, so a test sets the property itself and puts it
   * back when done.
   */
  /** Sets one of Mondrian's whole-number properties and returns what it was; see {@link #setMondrianFlag}. */
  public static int setMondrianNumber( String field, int value ) throws Exception {
    Object props = Class.forName( "mondrian.olap.MondrianProperties", true, loader() ).getMethod( "instance" ).invoke( null );
    Object property = props.getClass().getField( field ).get( props );
    int was = (Integer) property.getClass().getMethod( "get" ).invoke( property );
    property.getClass().getMethod( "set", int.class ).invoke( property, value );
    return was;
  }

  public static boolean setMondrianFlag( String field, boolean value ) throws Exception {
    Object props = Class.forName( "mondrian.olap.MondrianProperties", true, loader() ).getMethod( "instance" ).invoke( null );
    Object property = props.getClass().getField( field ).get( props );
    boolean was = (Boolean) property.getClass().getMethod( "get" ).invoke( property );
    property.getClass().getMethod( "set", boolean.class ).invoke( property, value );
    return was;
  }
}
