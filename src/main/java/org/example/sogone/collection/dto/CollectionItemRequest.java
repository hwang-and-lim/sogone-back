package org.example.sogone.collection.dto;

import jakarta.validation.constraints.NotBlank;

/** 곡 담기 */
public record CollectionItemRequest(@NotBlank(message = "곡을 골라 주세요") String appleId) {
}
