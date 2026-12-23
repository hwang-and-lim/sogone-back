package org.example.sogone.tag.dto;

/** 추천 칩·자동완성 항목 (category: MOOD · SITUATION · SEASON, 자유 태그면 null) */
public record TagChip(Long id, String name, String category) {
}
