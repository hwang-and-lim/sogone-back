package org.example.sogone.collection.dto;

import java.util.List;

import jakarta.validation.constraints.NotNull;

/** 곡 순서 바꾸기: 컬렉션의 곡 전체를 원하는 순서로 */
public record CollectionOrderRequest(@NotNull(message = "곡 목록을 보내 주세요") List<String> appleIds) {
}
