package org.example.sogone.tag.dto;

import java.util.List;

import jakarta.validation.constraints.NotNull;

/** 이 곡에 내가 단 태그를 이 목록으로 통째로 바꾼다 (최대 5개). isPublic은 글 없이 태그만 단 리뷰의 공개 여부이고, 없으면 그대로 둔다 */
public record TrackTagsRequest(@NotNull List<String> tags, Boolean isPublic) {
}
