package com.yonsion.easygis.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.yonsion.easygis.exception.EasyGisException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 可直接序列化为 JSON 的错误报告，内置 {@code maxErrorCollect} 上限防止脏数据过多导致 OOM。
 */
public final class ProcessErrorReport {

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private final int maxErrorCollect;
    private long totalErrors;
    private boolean truncated;
    private final List<ProcessErrorItem> items = new ArrayList<>();

    public ProcessErrorReport(int maxErrorCollect) {
        this.maxErrorCollect = Math.max(0, maxErrorCollect);
    }

    public synchronized void addError(ProcessErrorItem item) {
        totalErrors++;
        if (items.size() < maxErrorCollect) {
            items.add(item);
        } else {
            truncated = true;
        }
    }

    @JsonProperty("totalErrors")
    public long getTotalErrors() {
        return totalErrors;
    }

    @JsonProperty("maxErrorCollect")
    public int getMaxErrorCollect() {
        return maxErrorCollect;
    }

    @JsonProperty("truncated")
    public boolean isTruncated() {
        return truncated;
    }

    @JsonProperty("items")
    public List<ProcessErrorItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    public boolean hasErrors() {
        return totalErrors > 0;
    }

    public String toJson() {
        try {
            return JSON_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(this);
        } catch (JsonProcessingException e) {
            throw new EasyGisException("Failed to serialize ProcessErrorReport to JSON", e);
        }
    }
}
