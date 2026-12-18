/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.netbeans.modules.nbfx.platform.shell;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.netbeans.api.nbfx.layout.LayoutRegistry;
import org.netbeans.api.nbfx.layout.LayoutSpec;
import org.netbeans.api.nbfx.product.Product;
import org.netbeans.api.nbfx.views.ViewArea;
import org.netbeans.api.nbfx.views.ViewAreaRegistry;
import org.netbeans.modules.nbfx.platform.docking.DockTree;
import org.netbeans.modules.nbfx.platform.docking.DockTrees;
import org.netbeans.modules.nbfx.platform.docking.WindowLayoutRegistry;
import org.netbeans.modules.nbfx.platform.product.ProductComposition;
import org.netbeans.spi.nbfx.shell.WindowPane;
import org.openide.util.Lookup;

/**
 * Resolves the first-run composition from the registered panes and the product layout. The product's
 * {@link Product#layoutId()} selects a {@link LayoutSpec} from {@link LayoutRegistry}; without a
 * product or when the selected layout is absent, the neutral platform layout is used. The legacy
 * {@code NbFx/WindowLayouts} registry is read only as a compatibility fallback when no layout
 * resolves or the selected layout cannot compose; a product-specific legacy {@code default}
 * registration is not consulted while the neutral layout resolves.
 *
 * @since 1.0
 */
public final class WindowCompositionResolver {

    private static final Logger LOG = Logger.getLogger(WindowCompositionResolver.class.getName());
    private static final String NEUTRAL_LAYOUT_ID = "default";

    private WindowCompositionResolver() {
    }

    /** The current first-run composition. */
    public static WindowComposition resolve() {
        return resolve(Lookup.getDefault());
    }

    static WindowComposition resolve(Lookup lookup) {
        return resolve(lookup, ProductComposition.resolve(lookup).orElse(null),
                LayoutRegistry::find);
    }

    static WindowComposition resolve(Lookup lookup, Product product) {
        return resolve(lookup, product, LayoutRegistry::find);
    }

    static WindowComposition resolve(Lookup lookup, Function<String, Optional<LayoutSpec>> layouts) {
        return resolve(lookup, ProductComposition.resolve(lookup).orElse(null), layouts);
    }

    private static WindowComposition resolve(Lookup lookup, Product product,
            Function<String, Optional<LayoutSpec>> layouts) {
        List<WindowPane> panes = WindowPaneRegistry.discover();
        Optional<LayoutSpec> selected = selectLayout(product, layouts);
        if (selected.isPresent()) {
            try {
                return LayoutComposition.compose(selected.get(), panes);
            } catch (RuntimeException ex) {
                LOG.log(Level.WARNING, "Cannot apply layout " + selected.get().id()
                        + "; falling back to the declared composition", ex);
            }
        }
        return legacyComposition(panes);
    }

    static Optional<LayoutSpec> selectLayout(Lookup lookup,
            Function<String, Optional<LayoutSpec>> layouts) {
        return selectLayout(ProductComposition.resolve(lookup).orElse(null), layouts);
    }

    private static Optional<LayoutSpec> selectLayout(Product product,
            Function<String, Optional<LayoutSpec>> layouts) {
        if (product != null) {
            String productLayoutId = product.layoutId();
            Optional<LayoutSpec> layout = layouts.apply(productLayoutId);
            if (layout.isPresent()) {
                return layout;
            }
            LOG.warning("Product layout '" + productLayoutId
                    + "' is not registered; falling back to the neutral layout");
        }
        return layouts.apply(NEUTRAL_LAYOUT_ID);
    }

    private static WindowComposition legacyComposition(List<WindowPane> panes) {
        DockTree tree = WindowLayoutRegistry.defaultTree()
                .map(layout -> DockTrees.resolveDividers(layout,
                        role -> areaWeight(role, panes)))
                .orElse(null);
        return new WindowComposition(panes, tree);
    }

    /** The declared weight of the area a registered pane hosts, or {@code null}. */
    private static Double areaWeight(String role, List<WindowPane> panes) {
        return panes.stream()
                .filter(pane -> pane.role().name().equals(role))
                .map(WindowPane::area)
                .filter(area -> !area.isBlank())
                .flatMap(area -> ViewAreaRegistry.find(area).stream())
                .map(ViewArea::weight)
                .findFirst()
                .orElse(null);
    }
}
