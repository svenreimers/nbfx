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
package org.netbeans.modules.nbfx.platform.product;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.stream.Collectors;
import org.netbeans.api.nbfx.product.Product;

/**
 * Command-line build helper for product descriptor loading, provider generation and variant
 * build-plan selection.
 *
 * <pre>
 * ProductDescriptorTool validate &lt;product.yaml&gt;
 * ProductDescriptorTool generate &lt;product.yaml&gt; &lt;output.java&gt; &lt;package&gt; &lt;ClassName&gt;
 *         [--variant &lt;id&gt;]
 * ProductDescriptorTool plan &lt;product.yaml&gt; --variant &lt;id&gt;
 * </pre>
 */
public final class ProductDescriptorTool {

    private ProductDescriptorTool() {
    }

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        if (args.length == 0) {
            usage(err);
            return 2;
        }
        try {
            return switch (args[0]) {
                case "validate" -> validate(args, out, err);
                case "generate" -> generate(args, out, err);
                case "plan" -> plan(args, out, err);
                default -> {
                    usage(err);
                    yield 2;
                }
            };
        } catch (IOException | IllegalArgumentException ex) {
            err.println(ex.getMessage() == null ? ex.toString() : ex.getMessage());
            return 1;
        }
    }

    private static int validate(String[] args, PrintStream out, PrintStream err)
            throws IOException {
        if (args.length != 2) {
            usage(err);
            return 2;
        }
        ProductDescriptor descriptor = ProductDescriptorLoader.loadDescriptor(Path.of(args[1]));
        Product product = descriptor.product();
        StringBuilder summary = new StringBuilder("valid: ")
                .append(product.identity().id()).append(' ')
                .append(product.identity().version());
        if (descriptor.hasVariants()) {
            summary.append(" (").append(descriptor.family().id()).append(": ")
                    .append(descriptor.variants().stream().map(ProductVariant::id)
                            .collect(Collectors.joining(", ")))
                    .append(')');
        }
        out.println(summary);
        return 0;
    }

    private static int generate(String[] args, PrintStream out, PrintStream err)
            throws IOException {
        if (args.length != 5 && !(args.length == 7 && "--variant".equals(args[5]))) {
            usage(err);
            return 2;
        }
        String variantId = args.length == 7 ? args[6] : null;
        ProductDescriptor descriptor = ProductDescriptorLoader.loadDescriptor(Path.of(args[1]));
        Product product = selectProduct(descriptor, variantId);
        ProductProviderGenerator.write(product, args[3], args[4], Path.of(args[2]));
        out.println("wrote: " + args[2]);
        return 0;
    }

    private static int plan(String[] args, PrintStream out, PrintStream err)
            throws IOException {
        if (args.length != 4 || !"--variant".equals(args[2])) {
            usage(err);
            return 2;
        }
        String variantId = args[3];
        ProductDescriptor descriptor = ProductDescriptorLoader.loadDescriptor(Path.of(args[1]));
        if (!descriptor.hasVariants()) {
            throw new IllegalArgumentException("descriptor defines no variants");
        }
        if (variantId == null) {
            throw new IllegalArgumentException(
                    "descriptor defines variants; pass --variant <id>");
        }
        ProductVariant variant = descriptor.requireVariant(variantId);
        Product product = variant.product();
        out.println("family=" + descriptor.family().id());
        out.println("variant=" + variant.id());
        out.println("variant.name=" + variant.name());
        out.println("product.id=" + product.identity().id());
        out.println("product.name=" + product.identity().name());
        out.println("product.version=" + product.identity().version());
        out.println("clusters=" + String.join(",", variant.clusters()));
        out.println("kits=" + String.join(",", variant.kits()));
        return 0;
    }

    private static Product selectProduct(ProductDescriptor descriptor, String variantId) {
        if (descriptor.hasVariants()) {
            if (variantId == null) {
                throw new IllegalArgumentException(
                        "descriptor defines variants; pass --variant <id>");
            }
            return descriptor.requireVariant(variantId).product();
        }
        if (variantId != null) {
            throw new IllegalArgumentException("descriptor defines no variants");
        }
        return descriptor.product();
    }

    private static void usage(PrintStream err) {
        err.println("usage: ProductDescriptorTool validate <product.yaml>");
        err.println("       ProductDescriptorTool generate <product.yaml> <output.java>"
                + " <package> <ClassName> [--variant <id>]");
        err.println("       ProductDescriptorTool plan <product.yaml> --variant <id>");
    }
}
