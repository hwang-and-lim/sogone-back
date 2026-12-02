package org.example.sogone.music.repository;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.example.sogone.external.appleMusic.CatalogAlbum;
import org.example.sogone.external.appleMusic.CatalogArtist;
import org.example.sogone.external.appleMusic.CatalogTrack;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class CatalogUpsertRepository {
	private final NamedParameterJdbcTemplate jdbc;

	/* ========================= 장르 ========================= */

	/**
	 * Apple 장르 이름 → 소곤 장르 id.
	 * 반환 Map: (Apple 장르 이름 → genre_id). 입력 순서 유지는 서비스에서 처리
	 */
	public Map<String, Long> findGenreIdsByAppleNames(List<String> appleGenreNames) {
		if (appleGenreNames.isEmpty()) {
			return Map.of();
		}

		String sql = """
			SELECT apple_genre_name, genre_id
			FROM genre_apple_map
			WHERE apple_genre_name IN (:names)
			""";

		return jdbc.query(sql,
				Map.of("names", appleGenreNames),
				(rs, i) -> Map.entry(rs.getString("apple_genre_name"), rs.getLong("genre_id"))
			)
			.stream()
			.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a));
	}

	// slug로 장르 id 조회, 매핑 실패 시 쓸 기타(etc) 장르용
	public Long findGenreIdBySlug(String slug) {
		return jdbc.queryForObject(
			"SELECT id FROM genres WHERE slug = :slug",
			Map.of("slug", slug),
			Long.class
		);
	}

	/**
	 * 아티스트 upsert 후 DB id 반환.
	 * - DO NOTHING + RETURNING은 이미 있는 행이면 아무것도 반환하지 않는다
	 *   → id를 받으려면 반드시 DO UPDATE를 써야 한다
	 * - EXCLUDED: "이번에 넣으려던 값"을 가리키는 PostgreSQL 키워드
	 * - COALESCE(새 값, 기존 값): 곡 include로 온 아티스트는 artwork가 없을 수 있다.
	 *   null로 기존 이미지를 지우지 않도록 새 값이 있을 때만 덮어쓴다
	 * - primary_genre_id는 처음 저장할 때만 넣고 갱신하지 않는다 (곡마다 장르가 달라 흔들리지 않게)
	 */
	public Long upsertArtist(CatalogArtist artist, String name, Long primaryGenreId) {
		String sql = """
			INSERT INTO artists (primary_genre_id, apple_id, name, artwork_url, apple_url, synced_at)
			VALUES(:genreId, :appleId, :name, :artworkUrl, :appleUrl, now())
			ON CONFLICT (apple_id) DO UPDATE SET
				name = EXCLUDED.name,
				artwork_url = COALESCE(EXCLUDED.artwork_url, artists.artwork_url),
				apple_url   = COALESCE(EXCLUDED.apple_url, artists.apple_url),
				synced_at   = EXCLUDED.synced_at
			RETURNING id
			""";

		var params = new MapSqlParameterSource()
			.addValue("genreId", primaryGenreId)
			.addValue("appleId", artist.appleId())
			.addValue("name", name)
			.addValue("artworkUrl", artist.artworkUrl())
			.addValue("appleUrl", artist.appleMusicUrl());

		return jdbc.queryForObject(sql, params, Long.class);
	}

	/** 앨범 upsert 후 DB id 반환. 곡 조회 응답의 앨범은 속성이 다 있으므로 EXCLUDED로 전부 갱신 */
	public Long upsertAlbum(CatalogAlbum album, String artistDisplayName, Long primaryGenreId) {
		String sql = """
			INSERT INTO albums (primary_genre_id, apple_id, upc, title, artist_display_name,
			                    release_date, record_label, copyright, track_count, is_single,
			                    artwork_url, artwork_bg_color, apple_url, synced_at)
			VALUES (:genreId, :appleId, :upc, :title, :artistDisplayName,
			        :releaseDate, :recordLabel, :copyright, :trackCount, :single,
			        :artworkUrl, :artworkBgColor, :appleUrl, now())
			ON CONFLICT (apple_id) DO UPDATE SET
				upc                 = EXCLUDED.upc,
				title               = EXCLUDED.title,
				artist_display_name = EXCLUDED.artist_display_name,
				release_date        = EXCLUDED.release_date,
				record_label        = EXCLUDED.record_label,
				copyright           = EXCLUDED.copyright,
				track_count         = EXCLUDED.track_count,
				is_single           = EXCLUDED.is_single,
				artwork_url         = EXCLUDED.artwork_url,
				artwork_bg_color    = EXCLUDED.artwork_bg_color,
				apple_url           = EXCLUDED.apple_url,
				synced_at           = EXCLUDED.synced_at
			RETURNING id
			""";
		var params = new MapSqlParameterSource()
			.addValue("genreId", primaryGenreId)
			.addValue("appleId", album.appleId())
			.addValue("upc", album.upc())
			.addValue("title", album.title())
			.addValue("artistDisplayName", artistDisplayName)
			.addValue("releaseDate", album.releaseDate())   // LocalDate → DATE
			.addValue("recordLabel", album.recordLabel())
			.addValue("copyright", album.copyright())
			.addValue("trackCount", album.trackCount())
			.addValue("single", album.single())
			.addValue("artworkUrl", album.artworkUrl())
			.addValue("artworkBgColor", album.artworkBgColor())
			.addValue("appleUrl", album.appleMusicUrl());
		return jdbc.queryForObject(sql, params, Long.class);
	}

	/* ========================= 곡 ========================= */

	/** 곡 upsert 후 DB id 반환 */
	public Long upsertTrack(CatalogTrack track, Long albumId, Integer durationMs) {
		String sql = """
			INSERT INTO tracks (album_id, apple_id, isrc, title, artist_display_name, duration_ms,
			                    disc_number, track_number, composer, content_rating, release_date,
			                    preview_url, apple_url, synced_at)
			VALUES (:albumId, :appleId, :isrc, :title, :artistDisplayName, :durationMs,
			        :discNumber, :trackNumber, :composer, :contentRating, :releaseDate,
			        :previewUrl, :appleUrl, now())
			ON CONFLICT (apple_id) DO UPDATE SET
				album_id            = EXCLUDED.album_id,
				isrc                = EXCLUDED.isrc,
				title               = EXCLUDED.title,
				artist_display_name = EXCLUDED.artist_display_name,
				duration_ms         = EXCLUDED.duration_ms,
				disc_number         = EXCLUDED.disc_number,
				track_number        = EXCLUDED.track_number,
				composer            = EXCLUDED.composer,
				content_rating      = EXCLUDED.content_rating,
				release_date        = EXCLUDED.release_date,
				preview_url         = EXCLUDED.preview_url,
				apple_url           = EXCLUDED.apple_url,
				synced_at           = EXCLUDED.synced_at
			RETURNING id
			""";
		var params = new MapSqlParameterSource()
			.addValue("albumId", albumId)
			.addValue("appleId", track.appleId())
			.addValue("isrc", track.isrc())
			.addValue("title", track.title())
			.addValue("artistDisplayName", track.artistName())
			.addValue("durationMs", durationMs)
			.addValue("discNumber", track.discNumber())
			.addValue("trackNumber", track.trackNumber())
			.addValue("composer", track.composer())
			.addValue("contentRating", track.contentRating())
			.addValue("releaseDate", track.releaseDate())
			.addValue("previewUrl", track.previewUrl())
			.addValue("appleUrl", track.appleMusicUrl());
		return jdbc.queryForObject(sql, params, Long.class);
	}

	/* ========================= 연결 테이블 ========================= */

	/**
	 * 앨범-아티스트 연결. 리스트 순서가 곧 position.
	 * - ON CONFLICT DO NOTHING: 이미 연결돼 있으면 건너뜀 (복합 PK 충돌 무시)
	 * - batchUpdate: 여러 행을 한 번의 왕복으로 전송
	 */
	public void insertAlbumArtists(Long albumId, List<Long> artistIds) {
		String sql = """
			INSERT INTO album_artists (album_id, artist_id, position)
			VALUES (:albumId, :artistId, :position)
			ON CONFLICT DO NOTHING
			""";
		SqlParameterSource[] batch = IntStream.range(0, artistIds.size())
			.mapToObj(i -> new MapSqlParameterSource()
				.addValue("albumId", albumId)
				.addValue("artistId", artistIds.get(i))
				.addValue("position", i))
			.toArray(SqlParameterSource[]::new);
		jdbc.batchUpdate(sql, batch);
	}

	/** 곡-아티스트 연결. Apple이 역할을 주지 않아 role은 MAIN 고정 */
	public void insertTrackArtists(Long trackId, List<Long> artistIds) {
		String sql = """
			INSERT INTO track_artists (track_id, artist_id, role, position)
			VALUES (:trackId, :artistId, 'MAIN', :position)
			ON CONFLICT DO NOTHING
			""";
		SqlParameterSource[] batch = IntStream.range(0, artistIds.size())
			.mapToObj(i -> new MapSqlParameterSource()
				.addValue("trackId", trackId)
				.addValue("artistId", artistIds.get(i))
				.addValue("position", i))
			.toArray(SqlParameterSource[]::new);
		jdbc.batchUpdate(sql, batch);
	}

	/** 곡-장르 연결. 리스트 첫 번째가 대표 장르 (is_primary = true) */
	public void insertTrackGenres(Long trackId, List<Long> genreIds) {
		String sql = """
			INSERT INTO track_genres (track_id, genre_id, is_primary)
			VALUES (:trackId, :genreId, :primary)
			ON CONFLICT DO NOTHING
			""";
		SqlParameterSource[] batch = IntStream.range(0, genreIds.size())
			.mapToObj(i -> new MapSqlParameterSource()
				.addValue("trackId", trackId)
				.addValue("genreId", genreIds.get(i))
				.addValue("primary", i == 0))
			.toArray(SqlParameterSource[]::new);
		jdbc.batchUpdate(sql, batch);
	}

	/** 앨범 상세로 저장 완료 표시. AlbumQueryService는 이 값이 있는 앨범만 완전한 데이터로 본다 */
	public void markAlbumDetailSynced(Long albumId) {
		jdbc.update("UPDATE albums SET detail_synced_at = now() WHERE id = :albumId", Map.of("albumId", albumId));
	}

	/** 아티스트 상세로 저장 완료 표시. ArtistQueryService는 이 값이 있는 아티스트만 완전한 데이터로 본다 */
	public void markArtistDetailSynced(Long artistId) {
		jdbc.update("UPDATE artists SET detail_synced_at = now() WHERE id = :artistId", Map.of("artistId", artistId));
	}

	/**
	 * 비슷한 아티스트 저장 (similar_artists, 추천에서 다시 쓴다).
	 * Apple은 점수를 주지 않으므로 순서로 점수를 만든다: 1번째 1.0 → 마지막으로 갈수록 작아짐
	 * 같은 (source, artist, similar)면 점수·계산 시각만 갱신
	 */
	public void upsertSimilarArtists(String source, Long artistId, List<Long> similarArtistIds) {
		List<Long> others = similarArtistIds.stream().filter(id -> !id.equals(artistId)).distinct().toList();
		String sql = """
			INSERT INTO similar_artists (source, artist_id, similar_artist_id, similarity, computed_at)
			VALUES (:source, :artistId, :similarId, :similarity, now())
			ON CONFLICT (source, artist_id, similar_artist_id) DO UPDATE SET
				similarity  = EXCLUDED.similarity,
				computed_at = EXCLUDED.computed_at
			""";
		SqlParameterSource[] batch = IntStream.range(0, others.size())
			.mapToObj(i -> new MapSqlParameterSource()
				.addValue("source", source)
				.addValue("artistId", artistId)
				.addValue("similarId", others.get(i))
				.addValue("similarity", (float)(others.size() - i) / others.size()))
			.toArray(SqlParameterSource[]::new);
		jdbc.batchUpdate(sql, batch);
	}

	public void deleteAlbumArtists(Long albumId) {
		jdbc.update("DELETE FROM album_artists WHERE album_id = :albumId", Map.of("albumId", albumId));
	}

	public void updateArtistPrimaryGenre(Long artistId, Long genreId) {
		jdbc.update(
			"UPDATE artists SET primary_genre_id = :genreId WHERE id = :artistId",
			Map.of("genreId", genreId, "artistId", artistId));
	}
	
	public void insertAlbumArtistIfAbsent(Long albumId, Long artistId) {
		String sql = """
			INSERT INTO album_artists (album_id, artist_id, position)
			SELECT :albumId, :artistId, COALESCE(MAX(position) + 1, 0)
			FROM album_artists
			WHERE album_id = :albumId
			ON CONFLICT DO NOTHING
			""";
		jdbc.update(sql, Map.of("albumId", albumId, "artistId", artistId));
	}
}
