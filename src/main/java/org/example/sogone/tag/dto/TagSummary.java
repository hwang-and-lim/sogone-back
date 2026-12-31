package org.example.sogone.tag.dto;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.IntStream;

/** 태그 (id·이름) */
public record TagSummary(Long id, String name) {

	/** 같은 순서의 tag_ids·tag_names 배열 컬럼을 목록으로 */
	public static List<TagSummary> fromArrays(ResultSet rs) throws SQLException {
		Long[] ids = (Long[])rs.getArray("tag_ids").getArray();
		String[] names = (String[])rs.getArray("tag_names").getArray();
		return IntStream.range(0, ids.length).mapToObj(i -> new TagSummary(ids[i], names[i])).toList();
	}
}
