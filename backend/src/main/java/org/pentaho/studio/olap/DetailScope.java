package org.pentaho.studio.olap;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.olap4j.CellSet;
import org.olap4j.CellSetAxis;
import org.olap4j.OlapConnection;
import org.olap4j.OlapWrapper;
import org.olap4j.Position;
import org.olap4j.metadata.Cube;
import org.olap4j.metadata.Hierarchy;
import org.olap4j.metadata.Member;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The query whose fact rows Show details lists. For most users that is the query of the clicked cell. When the user's
 * role sees only part of a hierarchy, Mondrian's cell value respects the role but its drill-through doesn't, so this
 * builds the query from the cell's own members, each replaced by the members below it the role sees in full.
 *
 * <p>It refuses ({@link Refused}) whatever it can't be sure about, and never falls back to the query it was given.</p>
 */
final class DetailScope {
  private static final Log LOG = LogFactory.getLog( DetailScope.class );
  /** Members a detail query may name; a role that grants more one by one has to pick a smaller cell. */
  static final int MAX_MEMBERS = 2_000;
  private static final String MEASURES = "[Measures]";

  /** Details that can't be shown; the message is for the user. */
  static final class Refused extends RuntimeException {
    Refused( String message ) {
      super( message );
    }
  }

  private final Access access;
  private final int max;

  DetailScope( Access access ) {
    this( access, MAX_MEMBERS );
  }

  DetailScope( Access access, int max ) {
    this.access = access;
    this.max = max;
  }

  /** What the user's role may see, as Mondrian tells it. */
  interface Access {
    /** Whether the role sees the whole hierarchy. */
    boolean all( Hierarchy h ) throws Exception;

    /** Whether the role sees the member and everything below it. */
    boolean all( Member m ) throws Exception;

    boolean parentChild( Hierarchy h ) throws Exception;

    /**
     * Whether a number for a member the role sees partly adds up only what the role sees. Comparing numbers can't
     * tell: under a "full" roll-up Mondrian answers a list of all visible children with the parent's whole number.
     */
    boolean addsUpVisibleOnly( Hierarchy h ) throws Exception;
  }

  /** The query to list rows for, and whether the number on screen counts rows that query leaves out. */
  static final class Limited {
    final String mdx;
    final boolean numberHasMore;

    Limited( String mdx, boolean numberHasMore ) {
      this.mdx = mdx;
      this.numberHasMore = numberHasMore;
    }
  }

  /**
   * The query to list rows for instead of the cell's own, or null when the role sees every hierarchy of the cube in
   * full and the cell's own query will do.
   *
   * @param cell the result of the single-cell query
   */
  Limited limitedQuery( CellSet cell ) {
    try {
      Cube cube = cell.getMetaData().getCube();
      Set<String> partial = new LinkedHashSet<>();
      for ( Hierarchy h : cube.getHierarchies() ) {
        if ( !MEASURES.equals( h.getUniqueName() ) && !access.all( h ) ) {
          partial.add( h.getUniqueName() );
        }
      }
      return partial.isEmpty() ? null : build( cube, cell, partial );
    } catch ( Refused e ) {
      throw e;
    } catch ( Exception | LinkageError e ) {
      throw unreadable( e );
    }
  }

  private Limited build( Cube cube, CellSet cell, Set<String> partial ) throws Exception {
    Map<String, Map<String, Member>> at = new LinkedHashMap<>();
    long tuples = 1;
    for ( CellSetAxis axis : cell.getAxes() ) {
      if ( axis.getPositionCount() != 1 ) {
        throw new Refused( "Details are available for one cell at a time" );
      }
      take( at, axis.getPositions().get( 0 ) );
    }
    CellSetAxis slicer = cell.getFilterAxis();
    if ( slicer != null ) {
      if ( slicer.getPositionCount() == 0 ) {
        // filters that leave nothing; a query without filters has one position without members
        throw new Refused( "There are no rows behind this number" );
      }
      Set<List<String>> distinct = new LinkedHashSet<>();
      for ( Position p : slicer.getPositions() ) {
        take( at, p );
        List<String> names = new ArrayList<>();
        p.getMembers().forEach( m -> names.add( m.getUniqueName() ) );
        distinct.add( names );
      }
      tuples = distinct.size();
    }
    Map<String, Member> measures = at.remove( MEASURES );
    if ( measures == null || measures.size() != 1 ) {
      throw new Refused( "Details are available for one measure at a time" );
    }
    long product = 1;
    for ( Map<String, Member> s : at.values() ) {
      product *= s.size();
    }
    if ( product != tuples ) {
      // only pairs such as (France, Cars) or (Spain, Planes) would do this; the members alone would add (France, Planes)
      throw new Refused( "Details aren't available for this combination of filters with your role" );
    }

    List<String> sets = new ArrayList<>();
    int named = 0;
    boolean numberHasMore = false;
    for ( Hierarchy h : cube.getHierarchies() ) {
      boolean limited = partial.contains( h.getUniqueName() );
      Map<String, Member> given = at.remove( h.getUniqueName() );
      if ( given == null ) {
        if ( !limited ) {
          continue;
        }
        given = Map.of( h.getDefaultMember().getUniqueName(), h.getDefaultMember() );
      }
      if ( limited && access.parentChild( h ) ) {
        throw new Refused( "Details aren't available: your role sees only part of " + h.getCaption() );
      }
      Map<String, Member> keep = new LinkedHashMap<>();
      for ( Member m : given.values() ) {
        if ( m.isCalculated() ) {
          throw new Refused( "Details aren't available for " + m.getCaption() + " with your role" );
        }
        if ( limited ) {
          if ( !access.all( m ) && !access.addsUpVisibleOnly( h ) ) {
            numberHasMore = true;
          }
          visible( m, keep );
        } else {
          keep.put( m.getUniqueName(), m );
        }
      }
      named += keep.size();
      if ( keep.isEmpty() ) {
        throw new Refused( "Your role sees no rows behind this number" );
      }
      if ( named > max ) {
        throw tooMany();
      }
      sets.add( "{" + String.join( ", ", keep.keySet() ) + "}" );
    }
    if ( !at.isEmpty() ) {
      throw new Refused( "Details aren't available for this number with your role" );
    }
    String where = sets.stream().reduce( ( a, b ) -> "CrossJoin(" + a + ", " + b + ")" ).orElseThrow();
    String mdx = "SELECT {" + measures.keySet().iterator().next() + "} ON COLUMNS FROM [" + cube.getName().replace( "]", "]]" ) + "] WHERE " + where;
    return new Limited( mdx, numberHasMore );
  }

  private static void take( Map<String, Map<String, Member>> at, Position p ) {
    for ( Member m : p.getMembers() ) {
      at.computeIfAbsent( m.getHierarchy().getUniqueName(), k -> new LinkedHashMap<>() ).putIfAbsent( m.getUniqueName(), m );
    }
  }

  /** The highest members at or below m that the role sees in full; a member it sees nothing below adds nothing. */
  private void visible( Member m, Map<String, Member> keep ) throws Exception {
    if ( access.all( m ) ) {
      keep.put( m.getUniqueName(), m );
      if ( keep.size() > max ) {
        throw tooMany();
      }
      return;
    }
    for ( Member child : m.getChildMembers() ) {
      visible( child, keep );
    }
  }

  private static Refused unreadable( Throwable e ) {
    LOG.warn( "details refused: couldn't read what the role may see", e );
    return new Refused( "Details aren't available: what your role may see in this cube couldn't be read" );
  }

  private static Refused tooMany() {
    return new Refused( "Too many rows to list with your role. Choose a smaller number, for example one country" );
  }

  /**
   * Mondrian's own answer, by reflection: its classes are the platform's, not this plugin's. Anything that isn't a
   * plain "ALL" counts as partial, and a connection without a Mondrian role is refused.
   */
  static Access mondrian( OlapConnection con ) {
    try {
      ClassLoader cl = con.getClass().getClassLoader();
      Class<?> connection = Class.forName( "mondrian.olap.Connection", false, cl );
      Class<?> hierarchy = Class.forName( "mondrian.olap.Hierarchy", false, cl );
      Class<?> member = Class.forName( "mondrian.olap.Member", false, cl );
      Class<?> level = Class.forName( "mondrian.rolap.RolapLevel", false, cl );
      Class<?> roleClass = Class.forName( "mondrian.olap.Role", false, cl );
      Object role = connection.getMethod( "getRole" ).invoke( con.unwrap( connection ) );
      if ( role == null ) {
        throw new IllegalStateException( "no role" );
      }
      Method ofHierarchy = roleClass.getMethod( "getAccess", hierarchy );
      Method details = roleClass.getMethod( "getAccessDetails", hierarchy );
      Method policy = Class.forName( "mondrian.olap.Role$HierarchyAccess", false, cl ).getMethod( "getRollupPolicy" );
      Method ofMember = roleClass.getMethod( "getAccess", member );
      Method isParentChild = level.getMethod( "isParentChild" );
      return new Access() {
        @Override
        public boolean all( Hierarchy h ) throws Exception {
          return "ALL".equals( String.valueOf( ofHierarchy.invoke( role, ( (OlapWrapper) h ).unwrap( hierarchy ) ) ) );
        }

        @Override
        public boolean all( Member m ) throws Exception {
          return "ALL".equals( String.valueOf( ofMember.invoke( role, ( (OlapWrapper) m ).unwrap( member ) ) ) );
        }

        @Override
        public boolean addsUpVisibleOnly( Hierarchy h ) throws Exception {
          Object d = details.invoke( role, ( (OlapWrapper) h ).unwrap( hierarchy ) );
          return d != null && "PARTIAL".equals( String.valueOf( policy.invoke( d ) ) );
        }

        @Override
        public boolean parentChild( Hierarchy h ) throws Exception {
          for ( org.olap4j.metadata.Level l : h.getLevels() ) {
            if ( Boolean.TRUE.equals( isParentChild.invoke( ( (OlapWrapper) l ).unwrap( level ) ) ) ) {
              return true;
            }
          }
          return false;
        }
      };
    } catch ( Exception | LinkageError e ) {
      throw unreadable( e );
    }
  }
}
