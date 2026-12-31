package org.example.sogone.external.appleMusic;

import org.example.sogone.external.appleMusic.dto.AppleAlbum;
import org.example.sogone.external.appleMusic.dto.AppleAlbumResponse;
import org.example.sogone.external.appleMusic.dto.AppleArtistResponse;
import org.example.sogone.external.appleMusic.dto.AppleRelationship;
import org.example.sogone.external.appleMusic.dto.AppleSearchResponse;
import org.example.sogone.external.appleMusic.dto.AppleTrackResponse;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

/**
 * HTTP interface로 호출할 Apple Music API 엔드포인트를 선언
 * 메서드를 호출하면 프록시가 URL을 만들어 RestClient로 요청
 */
@HttpExchange("/v1/catalog/{storefront}")
public interface AppleMusicApi {
	@GetExchange("/search")
	AppleSearchResponse search(
		@PathVariable String storefront,
		@RequestParam String term,
		@RequestParam String types,
		@RequestParam int limit,
		@RequestParam(required = false) Integer offset,
		@RequestParam("l") String language
	);

	@GetExchange("/songs/{id}")
	AppleTrackResponse track(
		@PathVariable String storefront,
		@PathVariable String id,
		@RequestParam(required = false) String include,
		@RequestParam("l") String language
	);

	// 곡 여러 개를 한 번에: GET /v1/catalog/{storefront}/songs?ids=1,2,3
	@GetExchange("/songs")
	AppleTrackResponse tracks(
		@PathVariable String storefront,
		@RequestParam String ids,
		@RequestParam(required = false) String include,
		@RequestParam("l") String language
	);

	@GetExchange("/albums/{id}")
	AppleAlbumResponse album(
		@PathVariable String storefront,
		@PathVariable String id,
		@RequestParam(required = false) String include,
		@RequestParam("l") String language
	);

	@GetExchange("/artists/{id}")
	AppleArtistResponse artist(
		@PathVariable String storefront,
		@PathVariable String id,
		@RequestParam(required = false) String views,   // top-songs,full-albums,similar-artists
		@RequestParam("l") String language
	);

	// 디스코그래피 다음 페이지: GET /v1/catalog/{storefront}/artists/{id}/view/full-albums?offset=25
	@GetExchange("/artists/{id}/view/full-albums")
	AppleRelationship<AppleAlbum> artistFullAlbums(
		@PathVariable String storefront,
		@PathVariable String id,
		@RequestParam(required = false) Integer offset,
		@RequestParam("l") String language
	);
}
