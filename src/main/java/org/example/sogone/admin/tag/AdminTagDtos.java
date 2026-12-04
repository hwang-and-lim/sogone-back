package org.example.sogone.admin.tag;

import java.time.Instant;
import java.util.List;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public final class AdminTagDtos {
	private AdminTagDtos() {
	}

	public record TagRef(Long id, String name) {
	}

	public record Creator(Long userId, String nickname) {
	}

	/** @param topGenres 이 태그가 많이 쓰인 장르 (최대 2개) */
	public record Candidate(Long tagId, String name, int userCount, int useCount, List<String> topGenres,
							Creator createdBy, Instant createdAt) {
	}

	/** @param similarity 지금은 "띄어쓰기를 지우면 같은 이름" 규칙만이라 항상 1.0 */
	public record MergeSuggestion(TagRef tag, TagRef suggestedCanonical, double similarity) {
	}

	public record TagRow(Long tagId, String name, boolean isOfficial, String category, String status,
						 boolean showInChips, TagRef canonicalTag, int userCount, int useCount, Instant createdAt) {
	}

	/** @param showInChips 없으면 true */
	public record PromoteRequest(@NotNull @Pattern(regexp = "MOOD|SITUATION|SEASON") String category,
								 Boolean showInChips) {
	}

	public record MergeRequest(@NotNull Long canonicalTagId) {
	}

	public record StatusRequest(@NotNull @Pattern(regexp = "ACTIVE|HIDDEN|RETIRED") String status) {
	}
}
