package cn.gzhu.know.document.controller;

import cn.gzhu.know.document.dto.DocumentListResponse;
import cn.gzhu.know.document.dto.DocumentUploadResponse;
import cn.gzhu.know.document.service.DocumentDeleteService;
import cn.gzhu.know.document.service.DocumentListService;
import cn.gzhu.know.document.service.DocumentUploadService;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/documents")
public class DocumentController {

	private final DocumentUploadService uploadService;
	private final DocumentListService listService;
	private final DocumentDeleteService deleteService;

	public DocumentController(DocumentUploadService uploadService, DocumentListService listService,
			DocumentDeleteService deleteService) {
		this.uploadService = uploadService;
		this.listService = listService;
		this.deleteService = deleteService;
	}

	@GetMapping
	public DocumentListResponse list(
			@RequestParam(name = "page", defaultValue = "1") int page,
			@RequestParam(name = "size", defaultValue = "20") int size) {
		return listService.list(page, size);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable("id") long id) {
		deleteService.delete(id);
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public DocumentUploadResponse upload(@RequestPart("file") MultipartFile file) {
		return uploadService.upload(file);
	}
}
