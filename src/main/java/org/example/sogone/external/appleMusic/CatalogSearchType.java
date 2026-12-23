package org.example.sogone.external.appleMusic;

/** Apple 검색 종류 (search API의 types 값) */
public enum CatalogSearchType {
	SONGS("songs"),
	ALBUMS("albums"),
	ARTISTS("artists");

	private final String appleName;

	CatalogSearchType(String appleName) {
		this.appleName = appleName;
	}

	public String appleName() {
		return appleName;
	}
}
