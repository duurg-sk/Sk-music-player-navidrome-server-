export interface YouTubeSongCandidate {
  id: string;
  title: string;
  artist: string;
  album?: string;
  duration: number; // in seconds
  rawTitle: string;
  channelTitle: string;
}

export class YouTubeMetadataService {
  private static publicInstances = [
    'https://inv.tux.pizza',
    'https://vid.puffyan.us',
    'https://invidious.nerdvpn.de',
    'https://inv.nadeko.net',
  ];

  /**
   * Cleans title string to extract likely song title and artist.
   * e.g., "The Weeknd - Blinding Lights (Official Music Video)" -> Artist: "The Weeknd", Title: "Blinding Lights"
   */
  static parseVideoTitle(rawTitle: string, channelName: string): { title: string; artist: string } {
    let clean = rawTitle;

    // Remove common non-song markers and video noise
    clean = clean.replace(
      /\s*(\(|\[)(Official (Music )?Video|Audio|Lyric(s)?( Video)?|Visualizer|HD|4K|Remastered|Performance|Live|Official)(\)|\])/gi,
      ''
    );
    clean = clean.replace(/\s*(\(|\[)(Explicit|Clean)(\)|\])/gi, '');
    clean = clean.replace(/\s*\|\s*.*$/gi, ''); // remove pipe suffixes

    // Check for "Artist - Title" pattern
    const dashMatch = clean.match(/^([^-–—]+)\s*[-–—]\s*(.+)$/);
    if (dashMatch) {
      const parsedArtist = dashMatch[1].trim().replace(/^"|"$/g, '');
      const parsedTitle = dashMatch[2].trim().replace(/^"|"$/g, '');
      return {
        artist: parsedArtist,
        title: parsedTitle,
      };
    }

    // Fallback: title is cleaned string, artist is channel name
    return {
      title: clean.trim(),
      artist: channelName.replace(/\s*-\s*Topic$/i, '').trim(),
    };
  }

  /**
   * Filters out videos that are clearly not standalone songs (e.g. 1 hour loops, interviews, reactions)
   */
  static isLikelyMusicTrack(title: string, durationSec: number): boolean {
    const lower = title.toLowerCase();

    // Duration filter: songs are rarely under 60s or over 720s (12 minutes)
    if (durationSec > 0 && (durationSec < 60 || durationSec > 720)) {
      return false;
    }

    // Exclude noise
    const negativeKeywords = [
      'full album',
      'interview',
      'reaction',
      'review',
      'podcast',
      '1 hour',
      '10 hours',
      'hour loop',
      'behind the scenes',
      'tutorial',
      'documentary',
      'live stream',
      'teaser',
    ];

    return !negativeKeywords.some((neg) => lower.includes(neg));
  }

  /**
   * Searches for candidate tracks using official YouTube Data API v3 if an API key is provided,
   * otherwise queries public metadata endpoints.
   */
  static async searchCandidates(
    query: string,
    apiKey?: string,
    maxResults: number = 50
  ): Promise<YouTubeSongCandidate[]> {
    if (!query.trim()) return [];

    // 1. Official YouTube Data API v3 if user provided API key
    if (apiKey && apiKey.trim().length > 10) {
      try {
        const url = new URL('https://www.googleapis.com/youtube/v3/search');
        url.searchParams.set('part', 'snippet');
        url.searchParams.set('q', `${query} music`);
        url.searchParams.set('type', 'video');
        url.searchParams.set('videoCategoryId', '10'); // Music category
        url.searchParams.set('maxResults', String(Math.min(50, maxResults)));
        url.searchParams.set('key', apiKey.trim());

        const res = await fetch(url.toString());
        if (res.ok) {
          const data = await res.json();
          const items = data.items || [];
          return items
            .map((item: any) => {
              const snippet = item.snippet;
              const { title, artist } = this.parseVideoTitle(
                snippet.title || '',
                snippet.channelTitle || ''
              );
              return {
                id: item.id.videoId,
                rawTitle: snippet.title || '',
                channelTitle: snippet.channelTitle || '',
                title,
                artist,
                duration: 210, // estimated when using search endpoint
              };
            })
            .filter((c: YouTubeSongCandidate) => this.isLikelyMusicTrack(c.rawTitle, c.duration));
        }
      } catch (err) {
        console.warn('YouTube Data API search failed, trying fallback:', err);
      }
    }

    // 2. Open CORS music search (reliable in-browser music metadata candidate source)
    try {
      const cleanTerm = query.replace(/[^\w\s]/gi, ' ').trim();
      const itunesUrl = `https://itunes.apple.com/search?term=${encodeURIComponent(cleanTerm)}&media=music&entity=song&limit=${Math.min(50, maxResults)}`;
      const res = await fetch(itunesUrl, { signal: AbortSignal.timeout(3500) });
      if (res.ok) {
        const data = await res.json();
        const results = data.results || [];
        if (Array.isArray(results) && results.length > 0) {
          const candidates: YouTubeSongCandidate[] = results.map((item: any) => {
            const rawTitle = item.trackName || '';
            const artist = item.artistName || '';
            const duration = Math.round((item.trackTimeMillis || 0) / 1000);
            return {
              id: `track-${item.trackId}`,
              rawTitle,
              channelTitle: artist,
              title: rawTitle,
              artist,
              album: item.collectionName,
              duration,
            };
          });
          return candidates;
        }
      }
    } catch (err) {
      // ignore and continue to public instances
    }

    // 3. Fallback: Public Invidious instances
    for (const inst of this.publicInstances) {
      try {
        const url = `${inst}/api/v1/search?q=${encodeURIComponent(query)}&type=video`;
        const res = await fetch(url, { signal: AbortSignal.timeout(4000) });
        if (!res.ok) continue;

        const data = await res.json();
        if (Array.isArray(data)) {
          const candidates: YouTubeSongCandidate[] = [];
          for (const item of data) {
            const rawTitle = item.title || '';
            const channelName = item.author || '';
            const duration = item.lengthSeconds || 0;

            if (this.isLikelyMusicTrack(rawTitle, duration)) {
              const { title, artist } = this.parseVideoTitle(rawTitle, channelName);
              candidates.push({
                id: item.videoId,
                rawTitle,
                channelTitle: channelName,
                title,
                artist,
                duration,
              });
            }
            if (candidates.length >= maxResults) break;
          }
          if (candidates.length > 0) {
            return candidates;
          }
        }
      } catch {
        // try next instance
      }
    }

    return [];
  }
}
