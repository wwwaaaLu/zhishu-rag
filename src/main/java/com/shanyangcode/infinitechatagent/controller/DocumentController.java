package com.shanyangcode.infinitechatagent.controller;

import com.shanyangcode.infinitechatagent.service.DocumentService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/documents")
public class DocumentController {
  private final DocumentService service;
  public DocumentController(DocumentService service) { this.service = service; }

  // The existing global CORS policy is permissive. Keep this API local only.
  @ModelAttribute
  public void checkLocal(HttpServletRequest request) {
    LocalAccess.check(request);
  }

  @GetMapping
  public DocumentService.Library list() { return service.list(); }

  @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @ResponseStatus(HttpStatus.CREATED)
  public DocumentService.Item upload(@RequestParam("file") MultipartFile file) {
    return service.upload(file);
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable UUID id) { service.delete(id); }
}
