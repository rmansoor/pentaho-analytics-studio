/* SPDX-FileCopyrightText: 2026 CrossWalk Data
 * SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary */

package com.crosswalkdata.studio.analysis;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.pentaho.platform.api.engine.IPluginLifecycleListener;
import org.pentaho.platform.api.engine.PluginLifecycleException;
import org.pentaho.studio.common.ExtensionRegistrar;

import java.util.List;

/** Registers the .xview extension with the repository when the plugin loads (see {@link ExtensionRegistrar}). */
public class AnalysisLifecycleListener implements IPluginLifecycleListener {
  private static final Log LOG = LogFactory.getLog( AnalysisLifecycleListener.class );
  static final ExtensionRegistrar EXTENSIONS = new ExtensionRegistrar( "Analytics Studio", List.of( "xview" ) );

  @Override
  public void init() throws PluginLifecycleException {
    // nothing to do before beans are created
  }

  @Override
  public void loaded() throws PluginLifecycleException {
    // Never block server start; GET /system/status re-attempts on demand.
    LOG.warn( "Analytics Studio: " + EXTENSIONS.ensureRegistered() );
  }

  @Override
  public void unLoaded() throws PluginLifecycleException {
    // registrations are in-memory and disappear with the server
  }
}
