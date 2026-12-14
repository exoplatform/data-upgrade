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
package org.exoplatform.migration;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.InputStream;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import org.exoplatform.container.configuration.ConfigurationUnmarshaller;

/**
 * Pins the removal, on every page, of the windows of portlets that are no
 * longer deployed: a new plugin name, so that it runs once more on instances
 * where an older removal ran without touching the pages.
 */
public class RemovedPortletsPageWindowsRemovalUpgradeTest {

  private static final String CONFIGURATION = "conf/portal/configuration.xml";

  private static final String PLUGIN_NAME   = "RemovedPortletsPageWindowsRemovalUpgrade";

  @Test
  public void testConfigurationIsValid() throws Exception {
    assertTrue(new ConfigurationUnmarshaller().isValid(configurationUrl()));
  }

  @Test
  public void testRemovesWindowsAndCatalogInstanceOfRemovedPortlets() throws Exception {
    Element plugin = findPlugin();
    assertNotNull("Upgrade plugin " + PLUGIN_NAME + " not found", plugin);
    assertEquals("layout", plugin.getAttribute("profiles"));
    assertEquals("io.meeds.layout.plugin.upgrade.LayoutApplicationReferenceUpgradePlugin", childText(plugin, "type"));
    assertEquals("addUpgradePlugin", childText(plugin, "set-method"));

    Map<String, String> valueParams = new HashMap<>();
    NodeList valueParamNodes = plugin.getElementsByTagName("value-param");
    for (int i = 0; i < valueParamNodes.getLength(); i++) {
      Element valueParam = (Element) valueParamNodes.item(i);
      valueParams.put(childText(valueParam, "name"), childText(valueParam, "value"));
    }
    assertEquals("org.exoplatform.platform", valueParams.get("product.group.id"));
    assertEquals("true", valueParams.get("plugin.upgrade.execute.once"));
    // Synchronous: it saves whole layouts, which must not race a page publication
    assertEquals("false", valueParams.get("plugin.upgrade.async.execution"));

    Map<String, Map<String, String>> removals = new HashMap<>();
    NodeList objectParamNodes = plugin.getElementsByTagName("object-param");
    for (int i = 0; i < objectParamNodes.getLength(); i++) {
      Element object = (Element) ((Element) objectParamNodes.item(i)).getElementsByTagName("object").item(0);
      assertEquals("io.meeds.layout.model.ApplicationReferenceUpgrade", object.getAttribute("type"));
      Map<String, String> fields = new HashMap<>();
      NodeList fieldNodes = object.getElementsByTagName("field");
      for (int j = 0; j < fieldNodes.getLength(); j++) {
        Element field = (Element) fieldNodes.item(j);
        fields.put(field.getAttribute("name"), field.getTextContent().trim());
      }
      removals.put(fields.get("oldContentId"), fields);
    }
    assertEquals(3, removals.size());
    assertRemoval(removals.get("documents/DocumentsPortlet"));
    assertRemoval(removals.get("homepage-portlets/HomePageCalendarPortlet"));
    assertRemoval(removals.get("homepage-portlets/GettingStartedPortlet"));
  }

  private void assertRemoval(Map<String, String> fields) {
    assertNotNull(fields);
    assertEquals("remove", fields.get("modificationType"));
    assertEquals("true", fields.get("upgradePages"));
    assertEquals("true", fields.get("upgradePortletInstance"));
  }

  private Element findPlugin() throws Exception {
    Document document;
    try (InputStream inputStream = configurationUrl().openStream()) {
      document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(inputStream);
    }
    Element found = null;
    NodeList plugins = document.getElementsByTagName("component-plugin");
    for (int i = 0; i < plugins.getLength(); i++) {
      Element plugin = (Element) plugins.item(i);
      if (PLUGIN_NAME.equals(childText(plugin, "name"))) {
        assertEquals("Upgrade plugin " + PLUGIN_NAME + " declared twice", null, found);
        found = plugin;
      }
    }
    return found;
  }

  private URL configurationUrl() {
    URL url = getClass().getClassLoader().getResource(CONFIGURATION);
    assertNotNull(url);
    assertTrue("Unexpected configuration resolved: " + url, url.getPath().contains("data-upgrade-pages"));
    return url;
  }

  private String childText(Element element, String childName) {
    NodeList children = element.getChildNodes();
    for (int i = 0; i < children.getLength(); i++) {
      if (children.item(i) instanceof Element child && childName.equals(child.getTagName())) {
        return child.getTextContent().trim();
      }
    }
    return null;
  }

}
