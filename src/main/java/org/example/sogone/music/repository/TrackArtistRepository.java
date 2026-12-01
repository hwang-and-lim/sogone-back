package org.example.sogone.music.repository;

import java.util.List;

import org.example.sogone.music.entity.TrackArtist;
import org.example.sogone.music.entity.TrackArtistId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TrackArtistRepository extends JpaRepository<TrackArtist, TrackArtistId> {
	@Query("select ta from TrackArtist ta join fetch ta.artist where ta.track.id = :trackId order by ta.position")
	List<TrackArtist> findAllWithArtistByTrackId(@Param("trackId") Long trackId);

	/**
	 * 아티스트가 참여한 곡 (최신 발매순 5개).
	 * position은 "곡 안에서 이 아티스트의 순서"라 아티스트 곡 목록 정렬 기준으로는 쓰지 않는다
	 */
	@Query("""
		select ta from TrackArtist ta
		join fetch ta.track t
		where ta.artist.id = :artistId
		order by t.releaseDate desc nulls last, t.id desc
		limit 5
		""")
	List<TrackArtist> findAllWithTrackByArtistId(@Param("artistId") Long artistId);
}
