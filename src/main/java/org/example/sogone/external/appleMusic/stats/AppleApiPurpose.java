package org.example.sogone.external.appleMusic.stats;

/**
 * Apple 호출 용도. apple_api_daily_stats.purpose 컬럼에 이름 그대로 저장된다.
 */
public enum AppleApiPurpose {
	SEARCH,   // 통합 검색, 곡 검색
	TRACK,    // 곡 상세
	ALBUM,    // 앨범 상세
	ARTIST    // 아티스트 상세
}
