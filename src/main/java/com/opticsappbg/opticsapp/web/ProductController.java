package com.opticsappbg.opticsapp.web;

import com.opticsappbg.opticsapp.product.model.Product;
import com.opticsappbg.opticsapp.product.model.ProductCategory;
import com.opticsappbg.opticsapp.product.service.ProductService;
import com.opticsappbg.opticsapp.security.AuthenticationDetails;
import com.opticsappbg.opticsapp.user.model.UserRole;
import com.opticsappbg.opticsapp.web.dto.CreateOrderItemRequest;
import com.opticsappbg.opticsapp.web.dto.ProductLookupResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/products")
@RequiredArgsConstructor

public class ProductController {

    private final ProductService productService;

    @GetMapping("/brand-suggestions")
    public List<String> brandSuggestions(
            @RequestParam String query,
            @RequestParam String category) {
        return productService.getBrandSuggestions(query, category);
    }

    @GetMapping("/stocktake-brand-options")
    public List<String> stocktakeBrandOptions(
            @RequestParam(required = false, defaultValue = "") String category) {
        return productService.getBrandNamesForCategory(category);
    }

    @GetMapping("/order-model-suggestions")
    public List<String> modelSuggestions(
            @RequestParam String query,
            @RequestParam String category,
            @RequestParam String brand) {
        return productService.getModelSuggestions(query, category, brand);
    }

    @GetMapping("/stocktake-model-suggestions")
    public List<String> stocktakeModelSuggestions(
            @RequestParam String query,
            @RequestParam(required = false, defaultValue = "") String category,
            @RequestParam(required = false, defaultValue = "") String brand) {
        return productService.getStocktakeModelSuggestions(query, category, brand);
    }

    @GetMapping("/lookup")
    public List<ProductLookupResponse> productLookup(
            @RequestParam ProductCategory category,
            @RequestParam String brand,
            @RequestParam String model,
            @RequestParam(required = false) String sizeOrDiameter,
            @RequestParam BigDecimal sph,
            @RequestParam BigDecimal cyl,
            @RequestParam BigDecimal addPower,
            @RequestParam BigDecimal prism,
            @AuthenticationPrincipal AuthenticationDetails user) {

        CreateOrderItemRequest request = new CreateOrderItemRequest();

        request.setCategory(category);
        request.setBrand(brand);
        request.setModel(model);
        request.setSizeOrDiameter(sizeOrDiameter);
        request.setSph(sph);
        request.setCyl(cyl);
        request.setAddPower(addPower);
        request.setPrism(prism);

        boolean canViewPurchasePrice = canViewPurchasePrice(user);

        return productService.findProductsByCharacteristics(request)
                .stream()
                .map(product -> new ProductLookupResponse(
                        product.getId(),
                        product.getBarcode(),
                        product.getCategory(),
                        product.getBrand(),
                        product.getModel(),
                        product.getSizeOrDiameter(),
                        product.getSph(),
                        product.getCyl(),
                        product.getAddPower(),
                        product.getPrism(),
                        product.getRetailPrice(),
                        canViewPurchasePrice ? product.getPurchasePrice() : null
                ))
                .toList();
    }

    @GetMapping("/lookup-by-barcode")
    public ResponseEntity<?> lookupByBarcode(
            @RequestParam String barcode,
            @AuthenticationPrincipal AuthenticationDetails user) {

        try {
            Product product = productService.getByBarcode(barcode);

            return ResponseEntity.ok(
                    mapToLookupResponse(product, canViewPurchasePrice(user))
            );

        } catch (IllegalArgumentException e) {

            return ResponseEntity
                    .status(HttpStatus.NOT_FOUND)
                    .body(java.util.Map.of(
                            "message", e.getMessage()
                    ));
        }
    }

    private ProductLookupResponse mapToLookupResponse(
            Product product,
            boolean canViewPurchasePrice) {
        return new ProductLookupResponse(
                product.getId(),
                product.getBarcode(),
                product.getCategory(),
                product.getBrand(),
                product.getModel(),
                product.getSizeOrDiameter(),
                product.getSph(),
                product.getCyl(),
                product.getAddPower(),
                product.getPrism(),
                product.getRetailPrice(),
                canViewPurchasePrice ? product.getPurchasePrice() : null
        );
    }

    private boolean canViewPurchasePrice(AuthenticationDetails user) {
        return user.getRole() == UserRole.ADMIN
                || user.getRole() == UserRole.OWNER;
    }
}

