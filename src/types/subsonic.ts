export interface Song {
  id: string;
  title: string;
  album?: string;
  artist?: string;
  artistId?: string;
  albumId?: string;
  coverArt?: string;
  duration?: number; // seconds
  track?: number;
  year?: number;
  genre?: string;
  size?: number;
  suffix?: string;
  bitRate?: number;
  isAutoplayAdded?: boolean;
  isAutoQueue?: boolean;
  matchConfidence?: number; // 0 to 100%
  matchReason?: string;
  isPinnedOffline?: boolean;
  starred?: string | boolean;
  userRating?: number;
  playCount?: number;
  isLyricsMatch?: boolean;
  matchedLyricSnippet?: string;
  matchedLyricLine?: string;
  lyricsScore?: number;
}

export interface Album {
  id: string;
  name: string;
  artist?: string;
  artistId?: string;
  coverArt?: string;
  songCount?: number;
  duration?: number;
  year?: number;
  genre?: string;
  song?: Song[];
  starred?: string | boolean;
  playCount?: number;
}

export interface StoredQueue {
  id: string;
  name: string;
  timestamp: number;
  songs: Song[];
  currentIndex: number;
  currentSongTitle?: string;
}

export interface Artist {
  id: string;
  name: string;
  coverArt?: string;
  albumCount?: number;
}

export interface Playlist {
  id: string;
  name: string;
  songCount?: number;
  duration?: number;
  coverArt?: string;
  entry?: Song[];
}

export interface SubsonicResponseWrapper<T> {
  'subsonic-response': {
    status: 'ok' | 'failed';
    version: string;
    type?: string;
    serverVersion?: string;
    openSubsonic?: boolean;
    error?: {
      code: number;
      message: string;
    };
  } & T;
}

export type RepeatMode = 'off' | 'all' | 'one';

export type AudioFormat = 'raw' | 'mp3' | 'aac' | 'opus';
export type QualityPreset = 'original' | 'high' | 'standard' | 'data_saver';
export type QualityMode = 'manual' | 'smart_adaptive';

export interface TranscodingSettings {
  qualityMode: QualityMode;
  streamingFormat: AudioFormat;
  streamingBitrate: number; // 0 for raw, or 64, 96, 128, 192, 256, 320
  streamingQualityPreset: QualityPreset;
  downloadFormat: AudioFormat;
  downloadBitrate: number;
  downloadQualityPreset: QualityPreset;
  wifiQualityPreset: QualityPreset;
  mobileQualityPreset: QualityPreset;
  restrictMobileData: boolean;
}

export interface SmartAutoQueueSettings {
  enabled: boolean;
  refillThreshold: number; // e.g. 5
  maxAutoQueueSize: number; // e.g. 10
  minConfidence: number; // default 75
  youtubeApiKey?: string;
  saveToPlaylist?: boolean; // optional save recommendation batch to "{title} yt recommend"
}

export interface AutoQueueCandidate {
  id: string;
  title: string;
  artist: string;
  album?: string;
  duration?: number;
  matchedSong?: Song;
  confidence: number;
  matchReason: string;
}

export type DownloadStatus = 'idle' | 'downloading' | 'paused' | 'completed' | 'failed';

export interface DownloadRecord {
  id: string;
  song: Song;
  status: DownloadStatus;
  progress: number; // 0-100
  format: AudioFormat;
  bitrate: number;
  fileSize?: number;
  downloadedAt?: number;
  errorMessage?: string;
}

export interface PlayerState {
  currentSong: Song | null;
  isPlaying: boolean;
  currentPosition: number; // in seconds
  duration: number; // in seconds
  queue: Song[];
  currentIndex: number;
  repeatMode: RepeatMode;
  isShuffled: boolean;
  isLoadingSong: boolean;
  volume: number; // 0 to 1
  isSmartAutoQueueEnabled: boolean;
  activeBitrate: number;
  activeFormat: AudioFormat;
  isTranscodingActive: boolean;
  networkType: 'wifi' | 'cellular' | 'unknown';
  estimatedThroughputKbps: number;
}

export interface SyncedLyricLine {
  time: number; // in seconds
  text: string;
}

export interface StructuredLyricLineRaw {
  start?: number | string;
  value?: string;
  content?: string;
}

export interface StructuredLyricsEntry {
  lang?: string;
  synced?: boolean;
  line?: StructuredLyricLineRaw[] | StructuredLyricLineRaw;
  offset?: number;
}

export interface LyricsResult {
  songId: string;
  isSynced: boolean;
  lines: SyncedLyricLine[];
  plainText?: string;
  hasLyrics: boolean;
  source: 'opensubsonic' | 'subsonic' | 'none';
  error?: string;
}

export interface LyricsSearchResult {
  songId: string;
  song: Song;
  score: number;
  matchType: 'exact_phrase' | 'same_line' | 'all_words' | 'partial_words';
  matchedLine: string;
  snippet: string;
  highlightWords: string[];
}

