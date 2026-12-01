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
}
