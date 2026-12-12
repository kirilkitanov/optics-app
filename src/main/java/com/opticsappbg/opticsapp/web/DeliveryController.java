package com.opticsappbg.opticsapp.web;

import com.opticsappbg.opticsapp.delivery.model.Delivery;
import com.opticsappbg.opticsapp.delivery.service.DeliveryService;
import com.opticsappbg.opticsapp.delivery.service.ExcelDeliveryExportService;
import com.opticsappbg.opticsapp.delivery.service.ExcelDeliveryImportService;
import com.opticsappbg.opticsapp.product.service.ProductService;
import com.opticsappbg.opticsapp.supplier.service.SupplierService;
import com.opticsappbg.opticsapp.user.service.UserService;
import com.opticsappbg.opticsapp.web.dto.CreateDeliveryRequest;
import com.opticsappbg.opticsapp.web.dto.DeliveryImportPreview;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.security.core.Authentication;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import com.opticsappbg.opticsapp.supplier.service.SupplierPaymentService;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import jakarta.servlet.http.HttpSession;
import java.time.LocalDate;
import java.nio.charset.StandardCharsets;

@Controller
@RequestMapping("/deliveries")
@RequiredArgsConstructor
public class DeliveryController {

    private final DeliveryService deliveryService;
    private final SupplierPaymentService supplierPaymentService;
    private final ProductService productService;
    private final SupplierService supplierService;
    private final UserService userService;
    private final ExcelDeliveryImportService excelDeliveryImportService;
    private final ExcelDeliveryExportService excelDeliveryExportService;

    @GetMapping("/suppliers/search")
    @ResponseBody
    public Map<String, Object> searchSupplierSuggestions(
            @RequestParam String query,
            @RequestParam(defaultValue = "0") int page) {

        Page<com.opticsappbg.opticsapp.supplier.model.Supplier> suppliers =
                supplierService.searchSupplierSuggestions(query, page);

        List<Map<String, Object>> results = suppliers.getContent().stream()
                .map(supplier -> Map.<String, Object>of(
                        "id", supplier.getId(),
                        "companyName", supplier.getCompanyName()
                ))
                .toList();

        return Map.of(
                "results", results,
                "hasMore", suppliers.hasNext()
        );
    }

    @GetMapping
    public String showDeliveriesList(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,

            @RequestParam(required = false) String search,

            @RequestParam(defaultValue = "0") int page,

            @RequestParam(defaultValue = "50") int pageSize,

            Model model) {

        if (pageSize != 50 && pageSize != 100) {
            pageSize = 50;
        }

        if (page < 0) {
            page = 0;
        }

        Page<Delivery> deliveriesPage = deliveryService.searchDeliveries(
                search,
                startDate,
                endDate,
                PageRequest.of(page, pageSize)
        );

        if (deliveriesPage.getTotalPages() > 0
                && page >= deliveriesPage.getTotalPages()) {

            page = deliveriesPage.getTotalPages() - 1;

            deliveriesPage = deliveryService.searchDeliveries(
                    search,
                    startDate,
                    endDate,
                    PageRequest.of(page, pageSize)
            );
        }

        SupplierPaymentService.DeliveryPaymentSummary paymentSummary =
                supplierPaymentService.getDeliveryPaymentSummary(deliveriesPage.getContent());

        model.addAttribute("deliveries", deliveriesPage.getContent());
        model.addAttribute("deliveriesPage", deliveriesPage);
        model.addAttribute("currentPage", page);
        model.addAttribute("totalPages", deliveriesPage.getTotalPages());
        model.addAttribute("pageSize", pageSize);
        model.addAttribute("startDate", startDate);
        model.addAttribute("endDate", endDate);
        model.addAttribute("search", search);
        model.addAttribute("paidAmounts", paymentSummary.paidAmounts());
        model.addAttribute("remainingAmounts", paymentSummary.remainingAmounts());
        model.addAttribute("itemCounts", deliveryService.getDeliveryItemCounts(deliveriesPage.getContent()));

        return "deliveries/deliveries-list";
    }

    @GetMapping("/{id}")
    public String deliveryDetails(
            @PathVariable Long id,
            Model model) {

        Delivery delivery = deliveryService.getDeliveryById(id);

        model.addAttribute("delivery", delivery);
        model.addAttribute(
                "payments",
                supplierPaymentService.getPaymentsForDelivery(id)
        );
        model.addAttribute(
                "paidAmount",
                supplierPaymentService.getTotalPaid(id)
        );
        model.addAttribute(
                "remainingAmount",
                supplierPaymentService.getRemainingAmount(id)
        );

        return "deliveries/deliveries-list";
    }

    @GetMapping("/new")
    public String showNewDeliveryForm(Model model) {

        model.addAttribute(
                "createDeliveryRequest",
                deliveryService.createNewDeliveryRequest()
        );

        return "deliveries/new-delivery";
    }

    @PostMapping(value = "/new", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public ResponseEntity<Map<String, String>> createDelivery(
            @RequestBody CreateDeliveryRequest request,
            Authentication authentication) {

        try {
            deliveryService.createDelivery(
                    request,
                    userService.getCurrentUser(authentication)
            );

            return ResponseEntity.ok(Map.of("redirectUrl", "/deliveries"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error",
                    e.getMessage() == null ? "Доставката не беше записана." : e.getMessage()
            ));
        }
    }

    @GetMapping("/{id}/edit")
    public String editDelivery(
            @PathVariable Long id,
            Model model) {

        CreateDeliveryRequest request = deliveryService.getDeliveryForEdit(id);
        model.addAttribute("createDeliveryRequest", request);
        model.addAttribute("deliveryId", id);

        if (request.getSupplierId() != null) {
            model.addAttribute(
                    "selectedSupplier",
                    supplierService.getSupplierById(request.getSupplierId())
            );
        }

        return "deliveries/new-delivery";
    }

    @GetMapping("/{id}/export")
    public ResponseEntity<byte[]> exportDelivery(@PathVariable Long id)
            throws IOException {

        byte[] excel = excelDeliveryExportService.exportDelivery(id);

        String filename = "delivery-" + id + ".xlsx";

        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename*=UTF-8''" +
                                URLEncoder.encode(filename, StandardCharsets.UTF_8)
                )
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                ))
                .body(excel);
    }

    @PostMapping(value = "/{id}/edit", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public ResponseEntity<Map<String, String>> updateDelivery(
            @PathVariable Long id,
            @RequestBody CreateDeliveryRequest request) {

        try {
            deliveryService.updateDelivery(id, request);
            return ResponseEntity.ok(Map.of("redirectUrl", "/deliveries"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error",
                    e.getMessage() == null ? "Доставката не беше редактирана." : e.getMessage()
            ));
        }
    }

    @GetMapping("/import")
    public String showDeliveryImportPage() {
        return "deliveries/delivery-import";
    }

    @PostMapping("/import")
    public String startDeliveryImport(
            @ModelAttribute("createDeliveryRequest") CreateDeliveryRequest request,
            Model model) {

        model.addAttribute("createDeliveryRequest", request);

        return "deliveries/delivery-import";
    }

    @PostMapping("/import/preview")
    public String previewDeliveryImport(
            @RequestParam("file") MultipartFile file,
            @ModelAttribute CreateDeliveryRequest request,
            HttpSession session,
            Model model) {

        model.addAttribute("createDeliveryRequest", request);

        try {
            DeliveryImportPreview preview =
                    excelDeliveryImportService.previewExcel(file);

            model.addAttribute("preview", preview);

            if (preview.isValid()) {
                String previewId = UUID.randomUUID().toString();
                session.setAttribute(
                        "deliveryImportPreview:" + previewId,
                        preview
                );
                model.addAttribute("previewId", previewId);
            }

        } catch (IllegalArgumentException | IOException e) {
            model.addAttribute("errorMessage", e.getMessage());
        }

        return "deliveries/delivery-import";
    }

    @PostMapping("/import/transfer")
    public String transferImportedItemsToDelivery(
            @RequestParam String previewId,
            @ModelAttribute("createDeliveryRequest") CreateDeliveryRequest request,
            HttpSession session,
            Model model) {

        Object storedPreview = session.getAttribute(
                "deliveryImportPreview:" + previewId
        );

        if (!(storedPreview instanceof DeliveryImportPreview preview)
                || !preview.isValid()) {
            model.addAttribute(
                    "errorMessage",
                    "Прегледът на Excel файла е изтекъл или не е намерен. Моля, качете файла отново."
            );
            return "deliveries/delivery-import";
        }

        CreateDeliveryRequest importedRequest =
                deliveryService.toDeliveryRequest(preview, request);

        session.removeAttribute("deliveryImportPreview:" + previewId);
        model.addAttribute("createDeliveryRequest", importedRequest);

        if (importedRequest.getSupplierId() != null) {
            model.addAttribute(
                    "selectedSupplier",
                    supplierService.getSupplierById(importedRequest.getSupplierId())
            );
        }

        return "deliveries/new-delivery";
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> exportDeliveries(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,

            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,

            @RequestParam(required = false) String search)
            throws IOException {

        List<Delivery> deliveries = deliveryService.searchAllDeliveries(
                search,
                startDate,
                endDate
        );

        byte[] excel = excelDeliveryExportService.exportDeliveries(deliveries);

        String filename = "deliveries.xlsx";

        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename*=UTF-8''" +
                                URLEncoder.encode(filename, StandardCharsets.UTF_8)
                )
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                ))
                .body(excel);
    }
}