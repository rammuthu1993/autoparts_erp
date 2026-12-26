package com.autoparts.erp.inventory.controller;

import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.inventory.dto.RequirementListDtos.ItemResponse;
import com.autoparts.erp.inventory.dto.RequirementListDtos.ListResponse;
import com.autoparts.erp.inventory.dto.RequirementListDtos.SaveListRequest;
import com.autoparts.erp.inventory.dto.RequirementListDtos.UpdateStatusRequest;
import com.autoparts.erp.inventory.repository.RequirementListRepository;
import com.autoparts.erp.inventory.service.RequirementListPdfService;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import java.math.BigDecimal;
import java.time.Instant;
@RestController
@RequestMapping("/api/v1/inventory/requirement-lists")
public class RequirementListController {

    private final RequirementListRepository repository;
    private final RequirementListPdfService pdfService;

    public RequirementListController(
            RequirementListRepository repository,
            RequirementListPdfService pdfService
    ) {
        this.repository = repository;
        this.pdfService = pdfService;
    }

    @RequiresPermission("INVENTORY.VIEW")
    @GetMapping("/paged")
    public PageResponse<ListResponse> listPaged(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return repository.listPaged(status, search, page, size);
    }

    @RequiresPermission("INVENTORY.VIEW")
    @GetMapping("/{uuid}")
    public ListResponse getByUuid(@PathVariable UUID uuid) {
        return repository.findByUuid(uuid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Purchase order not found."));
    }

    @RequiresPermission("INVENTORY.VIEW")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ListResponse create(@Valid @RequestBody SaveListRequest req, Authentication auth) {
        return repository.create(req, auth != null ? auth.getName() : "system");
    }

    @RequiresPermission("INVENTORY.VIEW")
    @PutMapping("/{uuid}")
    public ListResponse update(@PathVariable UUID uuid, @Valid @RequestBody SaveListRequest req) {
        repository.findByUuid(uuid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Purchase order not found."));
        return repository.update(uuid, req);
    }

    @RequiresPermission("INVENTORY.VIEW")
    @PatchMapping("/{uuid}/status")
    public ListResponse updateStatus(@PathVariable UUID uuid, @Valid @RequestBody UpdateStatusRequest req) {
        repository.findByUuid(uuid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Purchase order not found."));
        return repository.updateStatus(uuid, req.status());
    }

    @RequiresPermission("INVENTORY.VIEW")
    @DeleteMapping("/{uuid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID uuid) {
        if (repository.delete(uuid) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Purchase order not found.");
        }
    }

    @RequiresPermission("INVENTORY.VIEW")
    @GetMapping("/{uuid}/pdf")
    public ResponseEntity<byte[]> downloadPdf(
            @PathVariable UUID uuid,
            @RequestParam(defaultValue = "false") boolean inline
    ) {
        ListResponse list = repository.findByUuid(uuid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Purchase order not found."));
        byte[] pdf = pdfService.generatePdf(list, repository.getBusinessProfile());
        String filename = list.referenceNumber() + ".pdf";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(
                (inline ? ContentDisposition.inline() : ContentDisposition.attachment()).filename(filename).build()
        );
        return new ResponseEntity<>(pdf, headers, HttpStatus.OK);
    }

    @RequiresPermission("INVENTORY.VIEW")
    @PostMapping("/preview-pdf")
    public ResponseEntity<byte[]> previewPdf(
            @Valid @RequestBody SaveListRequest req,
            @RequestParam(defaultValue = "true") boolean inline,
            Authentication auth
    ) {
        String actor = auth != null ? auth.getName() : "Inventory User";
        var previewItems = req.items().stream()
                .map(i -> new ItemResponse(
                        null,
                        i.productUuid(),
                        i.displayName().trim(),
                        i.displayName().trim(),
                        "",
                        i.partNo() != null ? i.partNo().trim() : "",
                        i.brandName() != null ? i.brandName().trim() : "",
                        i.description() != null ? i.description().trim() : "",
                        BigDecimal.ZERO,
                        i.requiredQty(),
                        "PCS",
                        i.remarks() != null ? i.remarks().trim() : ""
                ))
                .toList();
        ListResponse preview = new ListResponse(
                null,
                "DRAFT-PREVIEW",
                req.title().trim(),
                req.status() != null ? req.status() : "DRAFT",
                req.notes(),
                actor,
                Instant.now(),
                Instant.now(),
                previewItems
        );
        byte[] pdf = pdfService.generatePdf(preview, repository.getBusinessProfile());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(
                (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
                        .filename("purchase-order-preview.pdf")
                        .build()
        );
        return new ResponseEntity<>(pdf, headers, HttpStatus.OK);
    }
}
