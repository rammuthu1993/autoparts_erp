package com.autoparts.erp.inventory.controller;

import com.autoparts.erp.auth.security.annotation.RequiresPermission;
import com.autoparts.erp.common.dto.PageResponse;
import com.autoparts.erp.inventory.dto.NewProductEnquiryDtos.*;
import com.autoparts.erp.inventory.repository.NewProductEnquiryRepository;
import com.autoparts.erp.inventory.repository.NewProductEnquiryRepository.ImagePayload;
import com.autoparts.erp.inventory.service.NewProductEnquiryPdfService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/v1/inventory/new-product-enquiries")
public class NewProductEnquiryController {

    private final NewProductEnquiryRepository repository;
    private final NewProductEnquiryPdfService pdfService;
    private final ObjectMapper objectMapper;

    public NewProductEnquiryController(
            NewProductEnquiryRepository repository,
            NewProductEnquiryPdfService pdfService,
            ObjectMapper objectMapper
    ) {
        this.repository = repository;
        this.pdfService = pdfService;
        this.objectMapper = objectMapper;
    }

    @RequiresPermission("INVENTORY.VIEW")
    @GetMapping("/paged")
    public PageResponse<Response> listPaged(
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return repository.listPaged(search, page, size);
    }

    @RequiresPermission("INVENTORY.VIEW")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public Response create(
            @RequestParam("metadata") String metadataJson,
            MultipartHttpServletRequest request,
            Authentication auth
    ) throws IOException {
        SaveEnquiryMetadata meta = parseAndValidate(metadataJson);
        Map<String, ImagePayload> images = extractImages(request);
        return repository.create(meta, images, auth != null ? auth.getName() : "system");
    }

    @RequiresPermission("INVENTORY.VIEW")
    @PutMapping(value = "/{uuid}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Response update(
            @PathVariable UUID uuid,
            @RequestParam("metadata") String metadataJson,
            MultipartHttpServletRequest request
    ) throws IOException {
        repository.findByUuid(uuid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "New product enquiry not found."));
        SaveEnquiryMetadata meta = parseAndValidate(metadataJson);
        Map<String, ImagePayload> images = extractImages(request);
        return repository.update(uuid, meta, images);
    }

    @RequiresPermission("INVENTORY.VIEW")
    @PatchMapping("/{uuid}/status")
    public Response updateStatus(@PathVariable UUID uuid, @Valid @RequestBody UpdateStatusRequest req) {
        repository.findByUuid(uuid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "New product enquiry not found."));
        return repository.updateStatus(uuid, req.status());
    }

    @RequiresPermission("INVENTORY.VIEW")
    @DeleteMapping("/{uuid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID uuid) {
        if (repository.delete(uuid) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "New product enquiry not found.");
        }
    }

    @RequiresPermission("INVENTORY.VIEW")
    @GetMapping("/items/{itemUuid}/image")
    public ResponseEntity<byte[]> getItemImage(@PathVariable UUID itemUuid) {
        var img = repository.findItemImageByUuid(itemUuid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Image not found."));
        MediaType mediaType = MediaType.APPLICATION_OCTET_STREAM;
        if (img.contentType() != null && !img.contentType().isBlank()) {
            mediaType = MediaType.parseMediaType(img.contentType());
        }
        return ResponseEntity.ok().contentType(mediaType).body(img.data());
    }

    @RequiresPermission("INVENTORY.VIEW")
    @GetMapping("/{uuid}/pdf")
    public ResponseEntity<byte[]> getPdf(
            @PathVariable UUID uuid,
            @RequestParam(defaultValue = "false") boolean inline
    ) {
        Response enquiry = repository.findByUuid(uuid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "New product enquiry not found."));
        Map<UUID, byte[]> images = repository.findAllImagesForEnquiry(uuid);
        byte[] pdf = pdfService.generatePdf(enquiry, images, repository.getBusinessProfile());
        String filename = enquiry.referenceNumber() + ".pdf";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(
                (inline ? ContentDisposition.inline() : ContentDisposition.attachment()).filename(filename).build()
        );
        return new ResponseEntity<>(pdf, headers, HttpStatus.OK);
    }

    @RequiresPermission("INVENTORY.VIEW")
    @PostMapping(value = "/preview-pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> previewPdf(
            @RequestParam("metadata") String metadataJson,
            @RequestParam(value = "inline", defaultValue = "true") boolean inline,
            MultipartHttpServletRequest request,
            Authentication auth
    ) throws IOException {
        SaveEnquiryMetadata meta = parseAndValidate(metadataJson);
        Map<String, ImagePayload> uploaded = extractImages(request);
        Map<UUID, byte[]> savedImages = meta.editingUuid() != null
                ? repository.findAllImagesForEnquiry(meta.editingUuid())
                : Map.of();

        Map<UUID, byte[]> previewImages = new HashMap<>();
        List<ItemResponse> items = new ArrayList<>();
        for (SaveItemMetadata item : meta.items()) {
            UUID itemUuid = item.existingItemUuid() != null ? item.existingItemUuid() : UUID.randomUUID();
            ImagePayload up = uploaded.get(item.key());
            byte[] imgBytes = up != null ? up.data() : (!item.clearImage() ? savedImages.get(itemUuid) : null);
            if (imgBytes != null) previewImages.put(itemUuid, imgBytes);
            items.add(new ItemResponse(
                    itemUuid,
                    item.partNo(),
                    item.productName().trim(),
                    item.brandName(),
                    item.categoryName(),
                    item.notes(),
                    imgBytes != null,
                    up != null ? up.filename() : null,
                    up != null ? up.contentType() : null
            ));
        }

        Response preview = new Response(
                meta.editingUuid(),
                "NPE-PREVIEW",
                meta.title() != null && !meta.title().isBlank() ? meta.title().trim() : "New Product Enquiry",
                "DRAFT",
                meta.notes(),
                auth != null ? auth.getName() : "Inventory User",
                Instant.now(),
                Instant.now(),
                items
        );
        byte[] pdf = pdfService.generatePdf(preview, previewImages, repository.getBusinessProfile());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(
                (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
                        .filename("new-product-enquiry.pdf")
                        .build()
        );
        return new ResponseEntity<>(pdf, headers, HttpStatus.OK);
    }

    private SaveEnquiryMetadata parseAndValidate(String metadataJson) throws IOException {
        SaveEnquiryMetadata meta = objectMapper.readValue(metadataJson, SaveEnquiryMetadata.class);
        if (meta.items() == null || meta.items().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At least one product row is required.");
        }
        for (SaveItemMetadata item : meta.items()) {
            if (item.productName() == null || item.productName().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Product name is required.");
            }
        }
        return meta;
    }

    private static Map<String, ImagePayload> extractImages(MultipartHttpServletRequest request) throws IOException {
        Map<String, ImagePayload> map = new HashMap<>();
        for (Map.Entry<String, MultipartFile> entry : request.getFileMap().entrySet()) {
            String param = entry.getKey();
            MultipartFile file = entry.getValue();
            if (param.startsWith("image_") && file != null && !file.isEmpty()) {
                String key = param.substring("image_".length());
                map.put(key, new ImagePayload(file.getOriginalFilename(), file.getContentType(), file.getBytes()));
            }
        }
        return map;
    }
}
