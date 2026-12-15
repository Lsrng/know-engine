package cn.gzhu.know.tabular;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tabular")
public class TabularQueryController {

	private final TabularQueryService queryService;

	public TabularQueryController(TabularQueryService queryService) {
		this.queryService = queryService;
	}

	@PostMapping("/query")
	public TabularQueryResponse query(@Valid @RequestBody TabularQueryRequest request) {
		return queryService.query(request.question());
	}

}
