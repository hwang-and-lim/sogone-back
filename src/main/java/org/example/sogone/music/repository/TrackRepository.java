package org.example.sogone.music.repository;

import java.util.Optional;

import org.example.sogone.music.entity.Track;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TrackRepository extends JpaRepository<Track, Long> {
	@Query("select t from Track t join fetch t.album where t.appleId = :appleId")
	Optional<Track> findWithAlbumByAppleId(@Param("appleId") String appleId);
}
