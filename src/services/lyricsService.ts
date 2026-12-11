import { LyricsResult, Song, SyncedLyricLine } from '../types/subsonic';
import { SubsonicClient } from './subsonic';
import { lyricsIndexService } from './lyricsIndexService';

class LyricsService {
  private cache = new Map<string, LyricsResult>();
  private activeAbortController: AbortController | null = null;

  /**
   * Clears in-memory lyrics cache
   */
  clearCache() {
    this.cache.clear();
  }

  /**
   * Fetches lyrics for a song, prioritizing OpenSubsonic getLyricsBySongId,
   * falling back to standard Subsonic getLyrics, parsing LRC or plain text.
   */
  async getLyrics(song: Song): Promise<LyricsResult> {
    if (!song || !song.id) {
      return {
        songId: '',
        isSynced: false,
        lines: [],
        hasLyrics: false,
        source: 'none',
      };
    }

    // 1. Check in-memory cache
    if (this.cache.has(song.id)) {
      return this.cache.get(song.id)!;
    }

    // 1b. Check persistent lyrics index (enables offline playback lyrics)
    const indexedDoc = lyricsIndexService.getDocument(song.id);
    if (indexedDoc && indexedDoc.hasLyrics && indexedDoc.cleanLines.length > 0) {
      const cachedResult: LyricsResult = {
        songId: song.id,
        isSynced: indexedDoc.isSynced,
        lines: indexedDoc.cleanLines,
        plainText: indexedDoc.plainText,
        hasLyrics: true,
        source: indexedDoc.source,
      };
      this.cache.set(song.id, cachedResult);
      return cachedResult;
    }

    // 2. Abort previous in-flight request
    if (this.activeAbortController) {
      this.activeAbortController.abort();
    }
    const controller = new AbortController();
    this.activeAbortController = controller;

    try {
      // 3. Try OpenSubsonic getLyricsBySongId first
      const structuredList = await SubsonicClient.getLyricsBySongId(song.id);

      if (controller.signal.aborted) {
        throw new DOMException('Aborted', 'AbortError');
      }

      if (structuredList && structuredList.length > 0) {
        // Find first item with lines or synced = true
        for (const entry of structuredList) {
          const rawLines = entry.line;
          if (rawLines) {
            const lineArr = Array.isArray(rawLines) ? rawLines : [rawLines];
            const parsedLines: SyncedLyricLine[] = [];

            for (const item of lineArr) {
              const text = (item.value || item.content || '').trim();
              let startSec = 0;
              if (item.start !== undefined && item.start !== null) {
                const numericStart = typeof item.start === 'string' ? parseFloat(item.start) : item.start;
                // OpenSubsonic typically returns milliseconds (e.g. 12450)
                // If value is > 200, it's almost certainly milliseconds
                startSec = numericStart > 200 ? numericStart / 1000 : numericStart;
              }
              if (text) {
                parsedLines.push({
                  time: Math.max(0, startSec),
                  text,
                });
              }
            }

            if (parsedLines.length > 0) {
              parsedLines.sort((a, b) => a.time - b.time);
              const result: LyricsResult = {
                songId: song.id,
                isSynced: entry.synced !== false,
                lines: parsedLines,
                hasLyrics: true,
                source: 'opensubsonic',
              };
              this.cache.set(song.id, result);
              lyricsIndexService.indexSongLyrics(song, result).catch(() => {});
              return result;
            }
          }
        }
      }

      // 4. Fallback to standard Subsonic getLyrics
      const rawLyricsContent = await SubsonicClient.getLyrics(song.artist, song.title, song.id);

      if (controller.signal.aborted) {
        throw new DOMException('Aborted', 'AbortError');
      }

      if (rawLyricsContent && rawLyricsContent.trim().length > 0) {
        const parsed = this.parseLrcOrPlainText(rawLyricsContent);
        const result: LyricsResult = {
          songId: song.id,
          isSynced: parsed.isSynced,
          lines: parsed.lines,
          plainText: rawLyricsContent,
          hasLyrics: parsed.lines.length > 0,
          source: 'subsonic',
        };
        this.cache.set(song.id, result);
        lyricsIndexService.indexSongLyrics(song, result).catch(() => {});
        return result;
      }

      // 5. No lyrics found on server
      const emptyResult: LyricsResult = {
        songId: song.id,
        isSynced: false,
        lines: [],
        hasLyrics: false,
        source: 'none',
      };
      this.cache.set(song.id, emptyResult);
      lyricsIndexService.indexSongLyrics(song, emptyResult).catch(() => {});
      return emptyResult;
    } catch (err: any) {
      if (err.name === 'AbortError') {
        return {
          songId: song.id,
          isSynced: false,
          lines: [],
          hasLyrics: false,
          source: 'none',
        };
      }
      console.warn('Lyrics fetch error:', err);
      return {
        songId: song.id,
        isSynced: false,
        lines: [],
        hasLyrics: false,
        source: 'none',
        error: err?.message || 'Failed to connect to lyrics server',
      };
    }
  }

  /**
   * Parses LRC formatted timestamps like [01:23.45] or falls back to plain line-by-line
   */
  private parseLrcOrPlainText(content: string): { isSynced: boolean; lines: SyncedLyricLine[] } {
    const rawLines = content.split(/\r?\n/);
    const parsedSynced: SyncedLyricLine[] = [];
    const plainLines: SyncedLyricLine[] = [];

    // Regex matching timestamp tags: [mm:ss] or [mm:ss.xx] or [mm:ss.xxx]
    const timestampRegex = /\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?\]/g;

    for (const rawLine of rawLines) {
      const line = rawLine.trim();
      if (!line) continue;

      // Ignore LRC metadata headers like [ti:...], [ar:...], [al:...], [by:...], [offset:...]
      if (/^\[(ti|ar|al|by|offset|length|re|ve):/i.test(line)) {
        continue;
      }

      const matches = Array.from(line.matchAll(timestampRegex));
      if (matches.length > 0) {
        // Strip timestamps to obtain actual lyric text
        const text = line.replace(timestampRegex, '').trim();
        for (const match of matches) {
          const minutes = parseInt(match[1], 10);
          const seconds = parseInt(match[2], 10);
          const msStr = match[3] || '0';
          // Normalize 2-digit (centiseconds) or 3-digit (milliseconds)
          const fraction = msStr.length === 3 ? parseInt(msStr, 10) / 1000 : parseInt(msStr, 10) / 100;
          const totalSec = minutes * 60 + seconds + fraction;

          parsedSynced.push({
            time: Math.max(0, totalSec),
            text: text || '♪',
          });
        }
      } else {
        plainLines.push({
          time: -1,
          text: line,
        });
      }
    }

    if (parsedSynced.length > 0) {
      parsedSynced.sort((a, b) => a.time - b.time);
      return { isSynced: true, lines: parsedSynced };
    }

    return { isSynced: false, lines: plainLines };
  }

  /**
   * Calculates the active lyric line index for the current playback position
   */
  getActiveLineIndex(lines: SyncedLyricLine[], currentTimeSeconds: number): number {
    if (!lines || lines.length === 0) return -1;
    // Add 120ms lead-in anticipation for natural eye-flow
    const adjustedTime = currentTimeSeconds + 0.12;

    let low = 0;
    let high = lines.length - 1;
    let activeIdx = -1;

    while (low <= high) {
      const mid = Math.floor((low + high) / 2);
      if (lines[mid].time <= adjustedTime) {
        activeIdx = mid;
        low = mid + 1; // Look for a later line that also satisfies condition
      } else {
        high = mid - 1;
      }
    }

    return activeIdx;
  }
}

export const lyricsService = new LyricsService();
