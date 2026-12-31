package org.example.sogone.tag.dto;

/** 곡에 많이 붙은 태그 (count: 이 태그를 단 사람 수) */
public record TopTag(Long id, String name, int count) {
}
