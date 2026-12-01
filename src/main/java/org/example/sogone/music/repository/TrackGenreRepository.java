package org.example.sogone.music.repository;

import java.util.List;

import org.example.sogone.music.entity.TrackGenre;
import org.example.sogone.music.entity.TrackGenreId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TrackGenreRepository extends JpaRepository<TrackGenre, TrackGenreId> {
	@Query("select tg from TrackGenre tg join fetch tg.genre g where tg.track.id = :trackId order by tg.isPrimary desc, g.sortOrder")
	List<TrackGenre> findWithGenreByTrackId(@Param("trackId") Long trackId);
}
