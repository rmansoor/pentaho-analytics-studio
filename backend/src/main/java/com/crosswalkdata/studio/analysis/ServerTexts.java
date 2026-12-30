/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.analysis;

import org.pentaho.platform.api.engine.IPentahoSession;
import org.pentaho.platform.engine.core.system.PentahoSessionHolder;
import org.pentaho.platform.util.messages.LocaleHelper;

import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/**
 * The server's messages for people, in the user's language (CWBA-864): messages.properties beside this class, in English,
 * German, Spanish, French and Simplified Chinese. {0}, {1}… are replaced as they are, so a text needs no quote escaping.
 */
public final class ServerTexts {
  static final String BUNDLE = "com.crosswalkdata.studio.analysis.messages";

  private ServerTexts() {
  }

  /** The text for {@code key} in the user's language, English when it has none. */
  public static String text( String key, Object... args ) {
    return text( language(), key, args );
  }

  static String text( Locale locale, String key, Object... args ) {
    String s;
    try {
      s = ResourceBundle.getBundle( BUNDLE, locale == null ? Locale.ENGLISH : locale, ServerTexts.class.getClassLoader(),
        ResourceBundle.Control.getNoFallbackControl( ResourceBundle.Control.FORMAT_PROPERTIES ) ).getString( key );
    } catch ( MissingResourceException e ) {
      s = ResourceBundle.getBundle( BUNDLE, Locale.ROOT, ServerTexts.class.getClassLoader(),
        ResourceBundle.Control.getNoFallbackControl( ResourceBundle.Control.FORMAT_PROPERTIES ) ).getString( key );
    }
    for ( int i = 0; i < args.length; i++ ) {
      s = s.replace( "{" + i + "}", String.valueOf( args[ i ] ) );
    }
    return s;
  }

  /**
   * The language the user chose in the console, which the session keeps; then the request's, then the server's. The same
   * order as studio-common's NoDataAccess, so every message of one answer is in one language.
   */
  static Locale language() {
    IPentahoSession session = PentahoSessionHolder.getSession();
    Object chosen = session == null ? null : session.getAttribute( IPentahoSession.ATTRIBUTE_LOCALE_OVERRIDE );
    if ( chosen != null && !chosen.toString().isBlank() ) {
      return Locale.forLanguageTag( chosen.toString().trim().replace( '_', '-' ) );
    }
    Locale thread = LocaleHelper.getThreadLocaleOverride() != null ? LocaleHelper.getThreadLocaleOverride() : LocaleHelper.getThreadLocaleBase();
    if ( thread != null ) {
      return thread;
    }
    return session != null && session.getLocale() != null ? session.getLocale() : LocaleHelper.getLocale();
  }
}
