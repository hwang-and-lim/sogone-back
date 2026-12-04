package org.example.sogone.report.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** @param service WRONG_LINK·NOT_FOUND면 필수 */
public record TrackErrorReportRequest(
	@NotNull TrackErrorType errorType,
	MusicService service,
	@Size(max = 500) String memo
) {
}
