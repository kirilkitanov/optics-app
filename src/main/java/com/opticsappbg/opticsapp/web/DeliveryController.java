package com.opticsappbg.opticsapp.web;

import com.opticsappbg.opticsapp.delivery.model.Delivery;
import com.opticsappbg.opticsapp.delivery.service.DeliveryService;
import com.opticsappbg.opticsapp.delivery.service.DeliveryDraftService;
import com.opticsappbg.opticsapp.delivery.service.DeliveryDraftProcessingService;
import com.opticsappbg.opticsapp.delivery.service.ExcelDeliveryExportService;
import com.opticsappbg.opticsapp.delivery.service.ExcelDeliveryImportService;
import com.opticsappbg.opticsapp.product.service.ProductService;
import com.opticsappbg.opticsapp.supplier.service.SupplierService;
import com.opticsappbg.opticsapp.user.service.UserService;
import com.opticsappbg.opticsapp.web.dto.CreateDeliveryItemRequest;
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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.security.core.Authentication;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import com.opticsappbg.opticsapp.supplier.service.SupplierPaymentService;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.util.HashMap;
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
    private final DeliveryDraftService deliveryDraftService;
    private final DeliveryDraftProcessingService deliveryDraftProcessingService;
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

        Map<Long, BigDecimal> paidAmounts = new HashMap<>();
        Map<Long, BigDecimal> remainingAmounts = new HashMap<>();

        for (Delivery delivery : deliveriesPage.getContent()) {

            BigDecimal paid = supplierPaymentService.getTotalPaid(delivery.getId());

            BigDecimal remaining = delivery.getTotalAmount().subtract(paid);

            paidAmounts.put(delivery.getId(), paid);
            remainingAmounts.put(delivery.getId(), remaining);
        }

        model.addAttribute("deliveries", deliveriesPage.getContent());
        model.addAttribute("deliveriesPage", deliveriesPage);
        model.addAttribute("currentPage", page);
        model.addAttribute("totalPages", deliveriesPage.getTotalPages());
        model.addAttribute("pageSize", pageSize);
        model.addAttribute("startDate", startDate);
        model.addAttribute("endDate", endDate);
        model.addAttribute("search", search);
        model.addAttribute("paidAmounts", paidAmounts);
        model.addAttribute("remainingAmounts", remainingAmounts);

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
    public String showNewDeliveryForm(
            Model model,
            Authentication authentication,
            HttpSession session) {

        Long ownerUserId = userService.getCurrentUser(authentication).getId();

        // Всяко отваряне на „Нова доставка“ започва с чиста форма.
        // Не възстановяваме предишни чернови или данни от стара фактура.
        session.removeAttribute("activeDeliveryDraft:new");

        CreateDeliveryRequest request = new CreateDeliveryRequest();
        CreateDeliveryItemRequest initialItem = new CreateDeliveryItemRequest();
        initialItem.setCategory(com.opticsappbg.opticsapp.product.model.ProductCategory.LENS);
        initialItem.setQuantity(1);
        initialItem.setSph(BigDecimal.ZERO);
        initialItem.setCyl(BigDecimal.ZERO);
        initialItem.setAddPower(BigDecimal.ZERO);
        initialItem.setPrism(BigDecimal.ZERO);
        request.setItems(List.of(initialItem));

        var draft = deliveryDraftService.createFromRequest(request, ownerUserId, null);
        session.setAttribute("activeDeliveryDraft:new", draft.getId());

        model.addAttribute("createDeliveryRequest", request);
        model.addAttribute("deliveryDraftId", draft.getId());

        return "deliveries/new-delivery";
    }

    @PostMapping("/new")
    public String createDelivery(
            @ModelAttribute CreateDeliveryRequest request,
            Authentication authentication,
            RedirectAttributes redirectAttributes) {

        try {
            Delivery delivery = deliveryService.createDelivery(
                    request,
                    userService.getCurrentUser(authentication)
            );

            redirectAttributes.addFlashAttribute(
                    "successMessage",
                    "Доставката е записана успешно."
            );

            return "redirect:/deliveries";

        } catch (IllegalArgumentException e) {

            redirectAttributes.addFlashAttribute(
                    "errorMessage",
                    e.getMessage()
            );

            return "redirect:/deliveries/new";
        }
    }

    @GetMapping("/{id}/edit")
    public String editDelivery(
            @PathVariable Long id,
            Model model,
            Authentication authentication,
            HttpSession session) {

        Long ownerUserId = userService.getCurrentUser(authentication).getId();
        String sessionKey = "activeDeliveryDraft:edit:" + id;
        String draftId = (String) session.getAttribute(sessionKey);
        CreateDeliveryRequest request;

        if (draftId != null) {
            try {
                var existingDraft = deliveryDraftService.getDraft(draftId, ownerUserId);
                if ("EDITING".equals(existingDraft.getStatus())) {
                    request = deliveryDraftService.toDeliveryRequest(draftId, ownerUserId);
                    model.addAttribute("createDeliveryRequest", request);
                    model.addAttribute("deliveryId", id);
                    model.addAttribute("deliveryDraftId", draftId);
                    model.addAttribute("draftRecoveryMessage", existingDraft.getLastError());
                    if (request.getSupplierId() != null) {
                        model.addAttribute("selectedSupplier",
                                supplierService.getSupplierById(request.getSupplierId()));
                    }
                    return "deliveries/new-delivery";
                }
            } catch (RuntimeException ignored) {
                // Ако черновата вече не е налична, зареждаме доставката отново.
            }
            session.removeAttribute(sessionKey);
        }

        var recoverableDraft = deliveryDraftService.findLatestEditDraft(ownerUserId, id);
        if (recoverableDraft.isPresent()) {
            draftId = recoverableDraft.get().getId();
            session.setAttribute(sessionKey, draftId);
            request = deliveryDraftService.toDeliveryRequest(draftId, ownerUserId);
            model.addAttribute("createDeliveryRequest", request);
            model.addAttribute("deliveryId", id);
            model.addAttribute("deliveryDraftId", draftId);
            model.addAttribute("draftRecoveryMessage", recoverableDraft.get().getLastError());
            if (request.getSupplierId() != null) {
                model.addAttribute("selectedSupplier",
                        supplierService.getSupplierById(request.getSupplierId()));
            }
            return "deliveries/new-delivery";
        }

        request = deliveryService.getDeliveryForEdit(id);
        var draft = deliveryDraftService.createFromRequest(request, ownerUserId, id);
        session.setAttribute(sessionKey, draft.getId());

        model.addAttribute("createDeliveryRequest", request);
        model.addAttribute("deliveryId", id);
        model.addAttribute("deliveryDraftId", draft.getId());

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

    @PostMapping("/{id}/edit")
    public String updateDelivery(
            @PathVariable Long id,
            @ModelAttribute CreateDeliveryRequest request,
            RedirectAttributes redirectAttributes) {

        try {
            deliveryService.updateDelivery(id, request);

            redirectAttributes.addFlashAttribute(
                    "successMessage",
                    "Доставката е редактирана успешно."
            );

            return "redirect:/deliveries";
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute(
                    "errorMessage",
                    e.getMessage()
            );

            return "redirect:/deliveries/" + id + "/edit";
        }
    }

    @PostMapping("/drafts/{draftId}/header")
    @ResponseBody
    public ResponseEntity<Void> saveDeliveryDraftHeader(
            @PathVariable String draftId,
            @RequestBody CreateDeliveryRequest header,
            Authentication authentication) {

        Long ownerUserId = userService.getCurrentUser(authentication).getId();
        deliveryDraftService.saveHeader(draftId, ownerUserId, header);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/drafts/{draftId}/items/{lineNumber}")
    @ResponseBody
    public ResponseEntity<Void> saveDeliveryDraftItem(
            @PathVariable String draftId,
            @PathVariable int lineNumber,
            @RequestBody CreateDeliveryItemRequest item,
            Authentication authentication) {

        Long ownerUserId = userService.getCurrentUser(authentication).getId();
        deliveryDraftService.saveItem(draftId, ownerUserId, lineNumber, item);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/drafts/{draftId}/items/{lineNumber}")
    @ResponseBody
    public ResponseEntity<Void> removeDeliveryDraftItem(
            @PathVariable String draftId,
            @PathVariable int lineNumber,
            Authentication authentication) {

        Long ownerUserId = userService.getCurrentUser(authentication).getId();
        deliveryDraftService.removeItem(draftId, ownerUserId, lineNumber);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/drafts/{draftId}/save")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> saveDeliveryDraft(
            @PathVariable String draftId,
            @RequestBody CreateDeliveryRequest header,
            Authentication authentication,
            HttpSession session) {

        Long ownerUserId = userService.getCurrentUser(authentication).getId();
        try {
            Long deliveryId = deliveryDraftProcessingService.save(draftId, ownerUserId, header);

            java.util.Enumeration<String> sessionKeys = session.getAttributeNames();
            while (sessionKeys.hasMoreElements()) {
                String key = sessionKeys.nextElement();
                if (key.startsWith("activeDeliveryDraft:")
                        && draftId.equals(session.getAttribute(key))) {
                    session.removeAttribute(key);
                }
            }

            return ResponseEntity.ok(Map.of(
                    "deliveryId", deliveryId,
                    "redirectUrl", "/deliveries"
            ));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", exception.getMessage() == null
                            ? "Доставката не беше записана."
                            : exception.getMessage()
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
            Model model,
            Authentication authentication) {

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

        Long ownerUserId = userService.getCurrentUser(authentication).getId();
        var draft = deliveryDraftService.createFromPreview(preview, ownerUserId, request);
        CreateDeliveryRequest draftRequest =
                deliveryDraftService.toDeliveryRequest(draft.getId(), ownerUserId);

        // Премахваме preview от сесията само след успешно записване на черновата.
        session.removeAttribute("deliveryImportPreview:" + previewId);

        session.setAttribute("activeDeliveryDraft:new", draft.getId());
        model.addAttribute("createDeliveryRequest", draftRequest);
        model.addAttribute("deliveryDraftId", draft.getId());

        if (draftRequest.getSupplierId() != null) {
            model.addAttribute(
                    "selectedSupplier",
                    supplierService.getSupplierById(draftRequest.getSupplierId())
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