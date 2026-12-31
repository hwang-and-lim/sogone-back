package org.example.sogone.rating.repository;

/**
 * 평가 대상 (곡·앨범). 평가 API는 두 대상의 모양이 같아서(API 문서 6장) 테이블·컬럼 이름만 바꿔 같은 SQL을 쓴다.
 * 이 값들은 코드 안의 상수라 SQL에 이어 붙여도 안전하다
 */
public enum RatingTarget {
	TRACK("track_ratings", "track_id", "track_rating_id", "tracks"),
	ALBUM("album_ratings", "album_id", "album_rating_id", "albums");

	public final String ratingTable;     // 평가 테이블
	public final String targetColumn;    // 평가 테이블의 대상 id 컬럼
	public final String likeColumn;      // review_likes의 평가 id 컬럼
	public final String catalogTable;    // 대상(곡·앨범) 테이블

	RatingTarget(String ratingTable, String targetColumn, String likeColumn, String catalogTable) {
		this.ratingTable = ratingTable;
		this.targetColumn = targetColumn;
		this.likeColumn = likeColumn;
		this.catalogTable = catalogTable;
	}

	/**
	 * 리뷰로 보여 줄 평가인지 확인하는 SQL 조건: 글이 있거나 (곡이면) 보이는 태그가 달려 있다. 태그는 곡에만 달 수 있다
	 * @param rating 평가 테이블 이름이나 별칭
	 */
	public String hasReviewSql(String rating) {
		String hasText = rating + ".review IS NOT NULL";
		return this == ALBUM ? hasText : "(" + hasText + " OR EXISTS (SELECT 1" + tagsFrom(rating) + "))";
	}

	/** 작성자가 이 곡에 단 보이는 태그의 id 배열(tag_ids)과 이름 배열(tag_names) 컬럼. 앨범이면 빈 배열 */
	public String tagColumnsSql(String rating) {
		if (this == ALBUM) {
			return "ARRAY[]::bigint[] AS tag_ids, ARRAY[]::text[] AS tag_names";
		}
		String from = tagsFrom(rating) + " ORDER BY tt.created_at, g.id";
		return "ARRAY(SELECT g.id" + from + ") AS tag_ids, ARRAY(SELECT g.name::text" + from + ") AS tag_names";
	}

	private static String tagsFrom(String rating) {
		return " FROM track_tags tt JOIN tags g ON g.id = tt.tag_id WHERE tt.user_id = " + rating
			+ ".user_id AND tt.track_id = " + rating + ".track_id AND g.status = 'ACTIVE'";
	}
}
