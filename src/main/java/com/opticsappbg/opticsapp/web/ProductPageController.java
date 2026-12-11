package com.opticsappbg.opticsapp.web;

import com.opticsappbg.opticsapp.product.service.ExcelProductExportService;
import com.opticsappbg.opticsapp.product.service.ExcelProductImportService;
import com.opticsappbg.opticsapp.product.service.ProductService;
import com.opticsappbg.opticsapp.product.service.StockAdjustmentService;
import com.opticsappbg.opticsapp.security.AuthenticationDetails;
import com.opticsappbg.opticsapp.user.model.User;
import com.opticsappbg.opticsapp.user.service.UserService;
import com.opticsappbg.opticsapp.web.dto.ProductListItemDto;
import com.opticsappbg.opticsapp.web.dto.ProductListFilterRequest;
import com.opticsappbg.opticsapp.web.dto.ProductListPageDto;
import com.opticsappbg.opticsapp.web.dto.StockAdjustmentRequest;
import com.opticsappbg.opticsapp.web.dto.StockAdjustmentResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import com.opticsappbg.opticsapp.product.model.Product;
import com.opticsappbg.opticsapp.product.model.ProductCategory;

import java.io.IOException;
import java.util.List;

@Controller
@RequestMapping("/products")
@RequiredArgsConstructor
public class ProductPageController {

    private final ProductService productService;
    private final ExcelProductImportService excelProductImportService;
    private final ExcelProductExportService excelProductExportService;
    private final StockAdjustmentService stockAdjustmentService;
    private final UserService userService;

    @GetMapping
    public String productsPage(
            @RequestParam(required = false) Long selectedProductId,
            @ModelAttribute ProductListFilterRequest filters,
            Model model) {

        model.addAttribute("products", List.of());
        model.addAttribute("categories", ProductCategory.values());
        model.addAttribute("brands", productService.getUniqueBrandNames());

        model.addAttribute("selectedProductId", selectedProductId);
        model.addAttribute("filters", filters);
        model.addAttribute("activeSection", "products");

        return "products/products-list";
    }

    @GetMapping("/list-data")
    @ResponseBody
    public ProductListPageDto getProductsForList(
            @ModelAttribute ProductListFilterRequest filter,
            @RequestParam(defaultValue = "0") int offset,
            @RequestParam(defaultValue = "200") int limit,
            @RequestParam(defaultValue = "false") boolean quickSearch,
            Authentication authentication) {

        User currentUser = userService.getCurrentUser(authentication);
        boolean canViewPurchasePrice = userService.canViewPurchasePrice(currentUser.getRole());

        ProductService.ProductListSearchResult searchResult =
                productService.getProductListSearchResult(
                        filter,
                        offset,
                        limit,
                        quickSearch
                );

        List<ProductListItemDto> products = searchResult.products().stream()
                .map(product -> ProductListItemDto.from(product, canViewPurchasePrice))
                .toList();

        return new ProductListPageDto(
                products,
                searchResult.total(),
                searchResult.inStockCount(),
                searchResult.outOfStockCount(),
                searchResult.hasMore()
        );
    }
    @GetMapping("/filter-brands")
    @ResponseBody
    public List<String> getBrandFilters(
            @RequestParam(defaultValue = "") String category) {
        return productService.getBrandNamesForCategory(category);
    }

    @GetMapping("/model-suggestions")
    @ResponseBody
    public List<String> getModelSuggestions(
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "") String category,
            @RequestParam(defaultValue = "") String brand) {

        if (query.isBlank()) {
            return List.of();
        }

        return productService.getModelSuggestions(query, category, brand);
    }

    @GetMapping("/new")
    public String newProductPage(Model model) {
        model.addAttribute("product", new Product());
        model.addAttribute("categories", ProductCategory.values());
        model.addAttribute("isEdit", false);
        model.addAttribute("activeSection", "products");
        model.addAttribute("brandModelPairs", productService.getBrandModelPairs());
        model.addAttribute("brands", productService.getUniqueBrandNames());

        return "products/product-form";
    }

    @PostMapping("/new")
    public String createProduct(
            @ModelAttribute("product") Product product,
            RedirectAttributes redirectAttributes,
            Model model) {

        try {
            productService.createProduct(product);

            redirectAttributes.addFlashAttribute(
                    "successMessage",
                    "Продуктът е създаден успешно.");

            return "redirect:/products";

        } catch (IllegalArgumentException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            model.addAttribute("categories", ProductCategory.values());
            model.addAttribute("isEdit", false);
            model.addAttribute("activeSection", "products");

            model.addAttribute("brandModelPairs",
                    productService.getBrandModelPairs());

            model.addAttribute("brands",
                    productService.getUniqueBrandNames());

            return "products/product-form";
        }
    }

    @GetMapping("/{id}/edit")
    public String editProductPage(
            @PathVariable Long id,
            @ModelAttribute ProductListFilterRequest filters,
            Model model) {

        Product product = productService.getProductById(id);

        model.addAttribute("product", product);
        model.addAttribute("categories", ProductCategory.values());
        model.addAttribute("isEdit", true);
        model.addAttribute("filters", filters.stockFilter() == null
                ? new ProductListFilterRequest("non-zero", filters.search(), filters.category(),
                        filters.brand(), filters.model(), filters.sph(), filters.cyl(), filters.addPower())
                : filters);
        model.addAttribute("activeSection", "products");
        model.addAttribute("brandModelPairs", productService.getBrandModelPairs());
        model.addAttribute("brands", productService.getUniqueBrandNames());

        return "products/product-form";
    }

    @PostMapping("/{id}/edit")
    public String updateProduct(
            @PathVariable Long id,
            @org.springframework.web.bind.annotation.ModelAttribute("product")
            Product product,
            @RequestParam(required = false) String filterStockFilter,
            @RequestParam(required = false) String filterSearch,
            @RequestParam(required = false) String filterCategory,
            @RequestParam(required = false) String filterBrand,
            @RequestParam(required = false) String filterModel,
            @RequestParam(required = false) String filterSph,
            @RequestParam(required = false) String filterCyl,
            @RequestParam(required = false) String filterAddPower,
            RedirectAttributes redirectAttributes) {

        ProductListFilterRequest filters = new ProductListFilterRequest(
                filterStockFilter, filterSearch, filterCategory, filterBrand,
                filterModel, filterSph, filterCyl, filterAddPower
        );

        try {
            productService.updateProduct(id, product);

            redirectAttributes.addFlashAttribute(
                    "successMessage",
                    "Продуктът е редактиран успешно."
            );

            redirectAttributes.addAttribute("selectedProductId", id);
            redirectAttributes.addAttribute("stockFilter", filters.stockFilter());
            redirectAttributes.addAttribute("search", filters.search());
            redirectAttributes.addAttribute("category", filters.category());
            redirectAttributes.addAttribute("brand", filters.brand());
            redirectAttributes.addAttribute("model", filters.model());
            redirectAttributes.addAttribute("sph", filters.sph());
            redirectAttributes.addAttribute("cyl", filters.cyl());
            redirectAttributes.addAttribute("addPower", filters.addPower());

            return "redirect:/products";

        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute(
                    "errorMessage",
                    ex.getMessage()
            );

            return "redirect:/products/" + id + "/edit";
        }
    }

    @GetMapping("/import")
    public String importPage(Model model) {
        model.addAttribute("activeSection", "products");
        return "products/products-import";
    }

    @PostMapping("/import")
    public String importExcel(
            @RequestParam("file") MultipartFile file,
            RedirectAttributes redirectAttributes) {

        try {
            ExcelProductImportService.ImportResult result =
                    excelProductImportService.importExcel(file);

            redirectAttributes.addFlashAttribute(
                    "importResult", result
            );

        } catch (IllegalArgumentException | IOException ex) {
            redirectAttributes.addFlashAttribute(
                    "importError", ex.getMessage()
            );
        }

        return "redirect:/products/import";
    }

    @PostMapping("/export")
    public ResponseEntity<byte[]> exportExcel(
            @RequestBody ProductListFilterRequest filter,
            Authentication authentication) throws IOException {

        User currentUser = userService.getCurrentUser(authentication);

        boolean canViewPurchasePrice =
                userService.canViewPurchasePrice(currentUser.getRole());

        List<Long> productIds = productService.getAllFilteredProducts(filter)
                .stream()
                .map(Product::getId)
                .toList();

        byte[] file = excelProductExportService.exportExcel(
                productIds,
                canViewPurchasePrice
        );

        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"products.xlsx\""
                )
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                ))
                .contentLength(file.length)
                .body(file);
    }

    @PostMapping("/{id}/stock-adjustments")
    @ResponseBody
    public StockAdjustmentResponse adjustStock(
            @PathVariable Long id,
            @RequestBody StockAdjustmentRequest request,
            @AuthenticationPrincipal AuthenticationDetails details) {

        return stockAdjustmentService.adjustStock(
                id,
                request,
                details.getUserId()
        );
    }

    @PostMapping("/{id}/delete")
    public String deleteProduct(
            @PathVariable Long id,
            RedirectAttributes redirectAttributes) {

        try {
            productService.deleteProduct(id);

            redirectAttributes.addFlashAttribute(
                    "successMessage",
                    "Продуктът е изтрит успешно."
            );

            return "redirect:/products";

        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute(
                    "errorMessage",
                    ex.getMessage()
            );

            return "redirect:/products?selectedProductId=" + id;
        }
    }
}

