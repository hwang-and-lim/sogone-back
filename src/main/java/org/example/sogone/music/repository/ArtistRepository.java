package org.example.sogone.music.repository;

import java.util.Optional;

import org.example.sogone.music.entity.Artist;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import io.lettuce.core.dynamic.annotation.Param;

public interface ArtistRepository extends JpaRepository<Artist, Long> {
	Optional<Artist> findByAppleId(String appleId);

	@Query("select a from Artist a join fetch a.genre where a.appleId = :appleId")
	Optional<Artist> findWithGenreByAppleId(@Param("appleId") String appleId);
}
