package org.example.sogone.community.dto;

/** HOT 정렬의 기간 제한 */
public enum PostPeriod {
	DAY("1 day"), WEEK("7 days"), MONTH("1 month");

	private final String interval;

	PostPeriod(String interval) {
		this.interval = interval;
	}

	/** PostgreSQL interval 문자열 */
	public String interval() {
		return interval;
	}
}
