package cn.gzhu.know.excel;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@TableName("excel_column")
public class ExcelColumnEntity {

	@TableId(value = "id", type = IdType.AUTO)
	private Long id;

	private Long sheetId;

	private String columnKey;

	private Integer columnIndex;

	private String originalName;

	private String inferredType;

	private String unit;

	private String formatString;

	private Boolean formatAvailable;

	private String sampleValues;

	private LocalDateTime createdAt;

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public Long getSheetId() {
		return sheetId;
	}

	public void setSheetId(Long sheetId) {
		this.sheetId = sheetId;
	}

	public String getColumnKey() {
		return columnKey;
	}

	public void setColumnKey(String columnKey) {
		this.columnKey = columnKey;
	}

	public Integer getColumnIndex() {
		return columnIndex;
	}

	public void setColumnIndex(Integer columnIndex) {
		this.columnIndex = columnIndex;
	}

	public String getOriginalName() {
		return originalName;
	}

	public void setOriginalName(String originalName) {
		this.originalName = originalName;
	}

	public String getInferredType() {
		return inferredType;
	}

	public void setInferredType(String inferredType) {
		this.inferredType = inferredType;
	}

	public String getUnit() {
		return unit;
	}

	public void setUnit(String unit) {
		this.unit = unit;
	}

	public String getFormatString() {
		return formatString;
	}

	public void setFormatString(String formatString) {
		this.formatString = formatString;
	}

	public Boolean getFormatAvailable() {
		return formatAvailable;
	}

	public void setFormatAvailable(Boolean formatAvailable) {
		this.formatAvailable = formatAvailable;
	}

	public String getSampleValues() {
		return sampleValues;
	}

	public void setSampleValues(String sampleValues) {
		this.sampleValues = sampleValues;
	}

	public LocalDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(LocalDateTime createdAt) {
		this.createdAt = createdAt;
	}

}
