package org.example.sogone.music.repository;

import java.util.List;
import java.util.Optional;

import org.example.sogone.music.entity.Genre;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GenreRepository extends JpaRepository<Genre, Long> {

	/** 활성 장르 전체 (sort_order 순). 트리는 서비스에서 parent로 조립한다 */
	@Query("select g from Genre g where g.isActive = true order by g.sortOrder, g.id")
	List<Genre> findAllActive();

	@Query("select g from Genre g left join fetch g.parentGenre where g.slug = :slug and g.isActive = true")
	Optional<Genre> findActiveBySlug(@Param("slug") String slug);

	@Query("select g from Genre g where g.parentGenre.id = :parentId and g.isActive = true order by g.sortOrder, g.id")
	List<Genre> findActiveChildren(@Param("parentId") Long parentId);
}
