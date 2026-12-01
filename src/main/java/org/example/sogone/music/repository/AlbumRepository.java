package org.example.sogone.music.repository;

import java.util.Optional;

import org.example.sogone.music.entity.Album;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AlbumRepository extends JpaRepository<Album, Long> {
	Optional<Album> findByAppleId(String appleId);
}
