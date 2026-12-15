package cn.gzhu.know.document.controller;

import cn.gzhu.know.document.dto.DocumentUploadResponse;
import cn.gzhu.know.document.service.DocumentUploadService;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/documents")
public class DocumentController {

	private final DocumentUploadService uploadService;

	public DocumentController(DocumentUploadService uploadService) {
		this.uploadService = uploadService;
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public DocumentUploadResponse upload(@RequestPart("file") MultipartFile file) {
		return uploadService.upload(file);
	}
}
