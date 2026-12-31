package org.example.sogone.music.dto;

import java.time.LocalDate;
import java.util.List;

import org.example.sogone.music.entity.Track;
import org.example.sogone.music.entity.TrackArtist;
import org.example.sogone.music.entity.TrackGenre;
import org.example.sogone.tag.dto.TagSummary;
import org.example.sogone.tag.dto.TopTag;
import org.example.sogone.taste.dto.SimilarTrackItem;

public record TrackResponse(
	Long id,
	String appleId,
	String title,
	String artistDisplayName,
	Integer durationMs,
	Integer discNumber,
	Integer trackNumber,
	LocalDate releaseDate,
	String composer,
	String contentRating,
	String previewUrl,
	String appleMusicUrl,
	AlbumSummary album,
	List<ArtistSummary> artists,
	List<GenreResponse> genres,
	// 스트리밍 앱 바로가기 (판매 중지 곡이면 null)
	StreamingLinks links,
	// 별점 통계 (평가가 없으면 average만 null, 나머지는 0)
	RatingDetail rating,
	// 내 평가 (평가하지 않았거나 비로그인이면 null)
	MyRating myRating,
	// 이 곡에 내가 단 태그 (없거나 비로그인이면 빈 목록)
	List<TagSummary> myTags,
	// 이 곡에 많이 붙은 태그 (최대 5개, 단 사람 수 많은 순. 없으면 빈 목록)
	List<TopTag> topTags,
	// 비슷한 곡 (최대 10곡, 저장된 곡이 없으면 빈 목록)
	List<SimilarTrackItem> similarTracks,
	// Apple에서 내려간 곡이면 false. 평가 기록은 보여 주고 미리듣기·링크는 null
	boolean available,
	// true: Apple 장애·한도 초과로 DB에 있는 정보만으로 응답함 (일부 정보가 비어 있을 수 있음)
	boolean partial
) {
	/**
	 * @param rating   별점 통계 (track_stats)
	 * @param myRating 내 평가 (없으면 null)
	 * @param myTags   이 곡에 내가 단 태그
	 * @param topTags  이 곡에 많이 붙은 태그
	 * @param similarTracks 비슷한 곡
	 */
	public static TrackResponse from(Track track, List<TrackArtist> artists, List<TrackGenre> genres,
		RatingDetail rating, MyRating myRating, List<TagSummary> myTags, List<TopTag> topTags,
		List<SimilarTrackItem> similarTracks) {
		boolean available = track.isAvailable();
		return new TrackResponse(
			track.getId(),
			track.getAppleId(),
			track.getTitle(),
			track.getArtistDisplayName(),
			track.getDurationMs(),
			track.getDiscNumber(),
			track.getTrackNumber(),
			track.getReleaseDate(),
			track.getComposer(),
			track.getContentRating(),
			available ? track.getPreviewUrl() : null,
			track.getAppleUrl(),
			AlbumSummary.from(track.getAlbum()),
			artists.stream().map(ArtistSummary::from).toList(),
			genres.stream().map(GenreResponse::from).toList(),
			available ? StreamingLinks.of(track.getTitle(), track.getArtistDisplayName(), track.getAppleUrl()) : null,
			rating,
			myRating,
			myTags,
			topTags,
			similarTracks,
			available,
			false
		);
	}

	/** DB 정보만으로 응답할 때 표시 */
	public TrackResponse asPartial() {
		return new TrackResponse(id, appleId, title, artistDisplayName, durationMs, discNumber, trackNumber,
			releaseDate, composer, contentRating, previewUrl, appleMusicUrl, album, artists, genres, links, rating, myRating,
			myTags, topTags, similarTracks, available, true);
	}
}
