package org.pentaho.studio;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.pentaho.platform.api.engine.IPluginLifecycleListener;
import org.pentaho.platform.api.engine.PluginLifecycleException;
import org.pentaho.platform.api.mimetype.IMimeType;
import org.pentaho.platform.api.mimetype.IPlatformMimeResolver;
import org.pentaho.platform.api.repository2.unified.Converter;
import org.pentaho.platform.api.repository2.unified.IRepositoryContentConverterHandler;
import org.pentaho.platform.core.mimetype.MimeType;
import org.pentaho.platform.engine.core.system.PentahoSystem;

import java.util.Collections;
import java.util.List;

/**
 * Registers the Studio file extensions (.xview, .xtable, .xboard) with the repository's
 * mime resolver and content-converter handler so they can be saved through
 * PUT /api/repo/files/{path} and imported/exported like any other content - without
 * editing ImportHandlerMimeTypeDefinitions.xml on the server.
 * They reuse the platform's existing "application/json" mime type and its stream converter.
 */
public class StudioLifecycleListener implements IPluginLifecycleListener {
  private static final Log LOG = LogFactory.getLog( StudioLifecycleListener.class );
  public static final List<String> EXTENSIONS = List.of( "xview", "xtable", "xboard" );
  static final String MIME = "application/json";

  @Override
  public void init() throws PluginLifecycleException {
    // nothing to do before beans are created
  }

  @Override
  public void loaded() throws PluginLifecycleException {
    // Never block server start; the API re-attempts on demand (see SystemResource).
    LOG.warn( "Analytics Studio: " + ensureRegistered() );
  }

  private static volatile String lastError;

  /** Idempotent. Returns a one-line status that is also served by GET /system/status. */
  public static synchronized String ensureRegistered() {
    try {
      IRepositoryContentConverterHandler converters = PentahoSystem.get( IRepositoryContentConverterHandler.class );
      if ( converters != null && EXTENSIONS.stream().allMatch( e -> converters.getConverter( e ) != null ) ) {
        return "extensions registered " + EXTENSIONS;
      }
      register();
      boolean ok = converters != null && EXTENSIONS.stream().allMatch( e -> converters.getConverter( e ) != null );
      lastError = ok ? null : "registration did not take effect";
      return ok ? "extensions registered " + EXTENSIONS : "could not register extensions: " + lastError;
    } catch ( Throwable t ) {
      lastError = t.getClass().getSimpleName() + ": " + t.getMessage();
      LOG.error( "Analytics Studio: could not register file extensions " + EXTENSIONS, t );
      return "could not register extensions: " + lastError;
    }
  }

  static void register() {
    IPlatformMimeResolver resolver = PentahoSystem.get( IPlatformMimeResolver.class );
    IRepositoryContentConverterHandler converters = PentahoSystem.get( IRepositoryContentConverterHandler.class );
    if ( resolver == null || converters == null ) {
      LOG.warn( "Analytics Studio: mime resolver / converter handler unavailable; extensions not registered" );
      return;
    }
    IMimeType json = resolver.resolveMimeTypeForFileName( "probe.json" );
    Converter converter = json != null ? json.getConverter() : null;
    if ( converter == null ) {
      converter = converters.getConverter( "json" );
    }
    if ( converter == null ) {
      // The importer adds its converters lazily; the platform's stream converter is always published.
      converter = PentahoSystem.get( Converter.class, null, Collections.singletonMap( "name", "streamConverter" ) );
    }
    if ( converter == null ) {
      LOG.warn( "Analytics Studio: no converter registered for .json; extensions not registered" );
      return;
    }
    MimeType studio = new MimeType( json != null ? json.getName() : MIME, EXTENSIONS );
    studio.setConverter( converter );
    studio.setHidden( false );
    resolver.addMimeType( studio );
    for ( String ext : EXTENSIONS ) {
      converters.addConverter( ext, converter );
    }
    LOG.info( "Analytics Studio: registered repository extensions " + EXTENSIONS );
  }

  @Override
  public void unLoaded() throws PluginLifecycleException {
    // registrations are in-memory and disappear with the server
  }
}
