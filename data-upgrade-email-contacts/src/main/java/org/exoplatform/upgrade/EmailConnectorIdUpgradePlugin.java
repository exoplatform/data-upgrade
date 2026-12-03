/*
 * Copyright (C) 2026 eXo Platform SAS.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.exoplatform.upgrade;

import org.exoplatform.commons.upgrade.UpgradePluginException;
import org.exoplatform.commons.upgrade.UpgradePluginExecutionContext;
import org.exoplatform.commons.upgrade.UpgradeProductPlugin;
import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.container.PortalContainer;
import org.exoplatform.container.monitor.jvm.ServerStartupWaiter;
import org.exoplatform.container.xml.InitParams;
import org.exoplatform.emailConnector.service.EmailManagedDisconnectionService;
import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;

/**
 * Disconnects the users whose stored mail connector id is a number written in
 * another form than its canonical one ("012", "+12"). While stored ids were
 * compared as text, such a user was left out of the disconnection of a connector
 * whose provider changed and of the cleanup of a deleted connector, and may still
 * hold a setting for a connector that no longer applies. The selection and the
 * disconnections live in the email connector's disconnection service; this
 * plugin only triggers them once. The service is a Spring bean of the
 * connector's context, resolved when the plugin runs and after the server has
 * finished starting, as for the contact sort key upgrade of this module. A run
 * that leaves a user connected is reported failed, so the framework does not
 * count it, and the next startup runs the plugin again and selects the users
 * left, whether or not the platform version changed in between.
 */
public class EmailConnectorIdUpgradePlugin extends UpgradeProductPlugin {

  private static final Log    LOG         = ExoLogger.getExoLogger(EmailConnectorIdUpgradePlugin.class);

  private static final String DESCRIPTION = "Email connector id upgrade";

  public EmailConnectorIdUpgradePlugin(InitParams initParams) {
    super(initParams);
  }

  /**
   * Runs the plugin until one run completes. The framework counts a run only
   * when it returns normally, so a run that failed, was interrupted or left a
   * user connected is attempted again at the next startup. The base gate
   * refuses a run at the version the plugin's record holds, and that record
   * holds the running version when the plugin first ran at a startup where the
   * product group version did not change: the base gate would then refuse the
   * retry until the platform version changes.
   *
   * @param newVersion the running platform version
   * @param previousGroupVersion the version the product group had before
   * @param previousUpgradePluginExecution the plugin's record, null before its
   *          first run
   * @return true while no run of the plugin has completed
   */
  @Override
  public boolean shouldProceedToUpgrade(String newVersion,
                                        String previousGroupVersion,
                                        UpgradePluginExecutionContext previousUpgradePluginExecution) {
    int executionCount = previousUpgradePluginExecution == null ? 0 : previousUpgradePluginExecution.getExecutionCount();
    return !isExecuteOnlyOnce() || executionCount == 0;
  }

  @Override
  public void processUpgrade(String oldVersion, String newVersion) {
    long start = System.currentTimeMillis();
    int failed;
    try {
      awaitServerStartup();
      failed = disconnectUsersWithNonCanonicalConnectorId();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new UpgradePluginException(DESCRIPTION + " was interrupted, it will be attempted again at a later startup", e);
    } catch (Exception e) {
      throw new UpgradePluginException(DESCRIPTION + " did not complete, it will be attempted again at a later startup", e);
    }
    if (failed > 0) {
      throw new UpgradePluginException(DESCRIPTION + " left " + failed
          + " users connected, it will be attempted again at a later startup");
    }
    LOG.info("{} completed in {} ms", DESCRIPTION, System.currentTimeMillis() - start);
  }

  void awaitServerStartup() throws InterruptedException {
    ServerStartupWaiter.awaitServerStartup(PortalContainer.getInstance(), DESCRIPTION);
  }

  int disconnectUsersWithNonCanonicalConnectorId() throws Exception {
    return ExoContainerContext.getService(EmailManagedDisconnectionService.class).disconnectUsersWithNonCanonicalConnectorId();
  }
}
