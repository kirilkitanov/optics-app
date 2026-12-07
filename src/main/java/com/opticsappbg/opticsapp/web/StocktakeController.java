package com.opticsappbg.opticsapp.web;

import com.opticsappbg.opticsapp.stocktake.model.Stocktake;
import com.opticsappbg.opticsapp.stocktake.service.ExcelStocktakeImportService;
import com.opticsappbg.opticsapp.stocktake.service.StocktakeService;
import com.opticsappbg.opticsapp.product.service.ProductService;
import com.opticsappbg.opticsapp.web.dto.ProductListFilterRequest;
import com.opticsappbg.opticsapp.web.dto.ProductListItemDto;
import org.springframework.http.ResponseEntity;
import java.util.Map;
import com.opticsappbg.opticsapp.user.model.User;
import com.opticsappbg.opticsapp.user.service.UserService;
import com.opticsappbg.opticsapp.web.dto.StocktakeCountRequest;
import com.opticsappbg.opticsapp.web.dto.StocktakeImportPreviewDto;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.util.List;

@Controller
@RequestMapping("/stocktakes")
@RequiredArgsConstructor
public class StocktakeController {

    private final StocktakeService stocktakeService;
    private final UserService userService;
    private final ExcelStocktakeImportService excelStocktakeImportService;
    private final ProductService productService;

    @InitBinder
    public void initBinder(WebDataBinder binder) {
        binder.setAutoGrowCollectionLimit(10000);
    }

    @GetMapping("/products/search")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> searchProductsForStocktake(
            @RequestParam(defaultValue = "all") String stockFilter,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String brand,
            @RequestParam(required = false) String model,
            @RequestParam(required = false) String sph,
            @RequestParam(required = false) String cyl,
            @RequestParam(required = false) String addPower,
            @RequestParam(defaultValue = "0") int page,
            Authentication authentication) {

        page = Math.max(page, 0);

        ProductListFilterRequest filter = new ProductListFilterRequest(
                stockFilter, search, category, brand, model, sph, cyl, addPower
        );

        int pageSize = 100;
        long total = productService.countProductsForList(filter);
        int lastPage = total == 0 ? 0 : (int) Math.min((total - 1) / pageSize, Integer.MAX_VALUE / pageSize);
        page = Math.min(page, lastPage);

        User currentUser = userService.getCurrentUser(authentication);
        boolean canViewPurchasePrice =
                currentUser.getRole() == com.opticsappbg.opticsapp.user.model.UserRole.ADMIN
                        || currentUser.getRole() == com.opticsappbg.opticsapp.user.model.UserRole.OWNER;

        List<ProductListItemDto> products = productService.getProductsForList(
                        filter, page * pageSize, pageSize
                ).stream()
                .map(product -> ProductListItemDto.from(product, canViewPurchasePrice))
                .toList();

        return ResponseEntity.ok(Map.of(
                "products", products,
                "total", total,
                "page", page,
                "pageSize", pageSize
        ));
    }

    @PostMapping
    public String createStocktake(
            @RequestParam(defaultValue = "all") String stockFilter,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String brand,
            @RequestParam(required = false) String model,
            @RequestParam(required = false) String sph,
            @RequestParam(required = false) String cyl,
            @RequestParam(required = false) String addPower,
            Authentication authentication) {

        User currentUser = userService.getCurrentUser(authentication);

        ProductListFilterRequest filter = new ProductListFilterRequest(
                stockFilter, search, category, brand, model, sph, cyl, addPower
        );

        Stocktake stocktake = stocktakeService.createStocktake(filter, currentUser);

        return "redirect:/stocktakes/" + stocktake.getId();
    }

    @PostMapping("/{id}/save")
    public String saveStocktake(
            @PathVariable Long id,
            @ModelAttribute StocktakeCountRequest request,
            RedirectAttributes redirectAttributes) {

        stocktakeService.saveCountedQuantities(id, request);

        redirectAttributes.addFlashAttribute(
                "successMessage",
                "Ревизията е запазена успешно."
        );

        return "redirect:/stocktakes";
    }

    @PostMapping("/{id}/remove-zero-difference")
    public String removeUncountedAndZeroDifferenceItems(
            @PathVariable Long id,
            @ModelAttribute StocktakeCountRequest request,
            RedirectAttributes redirectAttributes) {

        int removed = stocktakeService.removeUncountedAndZeroDifferenceItems(id, request);
        redirectAttributes.addFlashAttribute(
                "successMessage",
                removed == 0
                        ? "Няма редове без разлика за премахване."
                        : "Премахнати са " + removed + " реда без разлика."
        );
        return "redirect:/stocktakes/" + id;
    }

    @PostMapping("/{id}/import/preview")
    public String previewImport(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file,
            HttpSession session,
            RedirectAttributes redirectAttributes) {

        try {
            StocktakeImportPreviewDto preview =
                    excelStocktakeImportService.previewExcel(id, file);

            session.setAttribute(
                    "stocktakeImportPreview_" + id,
                    preview
            );

            return "redirect:/stocktakes/" + id + "/import/preview";

        } catch (IOException | IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute(
                    "errorMessage",
                    ex.getMessage()
            );

            return "redirect:/stocktakes/" + id;
        }
    }

    @PostMapping("/{id}/import/confirm")
    public String confirmImport(
            @PathVariable Long id,
            HttpSession session,
            RedirectAttributes redirectAttributes) {

        String sessionKey = "stocktakeImportPreview_" + id;

        Object previewObject = session.getAttribute(sessionKey);

        if (!(previewObject instanceof StocktakeImportPreviewDto preview)) {
            redirectAttributes.addFlashAttribute(
                    "errorMessage",
                    "Няма наличен предварителен преглед. Качи Excel файла отново."
            );

            return "redirect:/stocktakes/" + id;
        }

        try {
            if (!id.equals(preview.stocktakeId())) {
                throw new IllegalArgumentException(
                        "Данните за импорта не съответстват на ревизията."
                );
            }

            excelStocktakeImportService.applyImport(preview);

            session.removeAttribute(sessionKey);

            redirectAttributes.addFlashAttribute(
                    "successMessage",
                    "Импортът е завършен успешно."
            );

            return "redirect:/stocktakes/" + id;

        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute(
                    "errorMessage",
                    ex.getMessage()
            );

            return "redirect:/stocktakes/" + id + "/import/preview";
        }
    }
}
