package org.example.sogone.music.repository;

import java.util.List;

import org.example.sogone.music.entity.Album;
import org.example.sogone.music.entity.AlbumArtist;
import org.example.sogone.music.entity.AlbumArtistId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AlbumArtistRepository extends JpaRepository<AlbumArtist, AlbumArtistId> {
	@Query("select aa from AlbumArtist  aa join fetch aa.artist where aa.album.id = :albumId order by aa.position")
	List<AlbumArtist> findAllWithArtistByAlbumId(@Param("albumId") Long albumId);

	@Query("""
			select aa.album from AlbumArtist aa
			where aa.artist.id = :artistId
			order by aa.album.releaseDate desc nulls last, aa.album.id desc
		""")
	List<Album> findAlbumsByArtistId(@Param("artistId") Long artistId);
}
