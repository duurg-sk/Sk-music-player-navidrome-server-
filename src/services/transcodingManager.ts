import { AudioFormat, QualityMode, QualityPreset, TranscodingSettings } from '../types/subsonic';

const TRANSCODING_SETTINGS_KEY = 'sk_transcoding_settings';

export class TranscodingManager {
  private settings: TranscodingSettings;
  private smoothedThroughputKbps: number = 3000; // start optimistic (~3Mbps)
  private bufferStallCount: number = 0;
  private listeners: Set<() => void> = new Set();

  constructor() {
    this.settings = this.loadSettings();
    this.setupNetworkListeners();
  }

  private loadSettings(): TranscodingSettings {
    try {
      const stored = localStorage.getItem(TRANSCODING_SETTINGS_KEY);
      if (stored) {
        return JSON.parse(stored);
      }
    } catch {}
    return {
      qualityMode: 'manual',
      streamingFormat: 'raw',
      streamingBitrate: 0, // 0 = raw/original
      streamingQualityPreset: 'original',
      downloadFormat: 'raw',
      downloadBitrate: 0,
      downloadQualityPreset: 'original',
      wifiQualityPreset: 'original',
      mobileQualityPreset: 'standard',
      restrictMobileData: false,
    };
  }

  saveSettings(newSettings: Partial<TranscodingSettings>) {
    this.settings = { ...this.settings, ...newSettings };
    localStorage.setItem(TRANSCODING_SETTINGS_KEY, JSON.stringify(this.settings));
    this.notify();
  }

  getSettings(): TranscodingSettings {
    return { ...this.settings };
  }

  subscribe(listener: () => void) {
    this.listeners.add(listener);
    return () => {
      this.listeners.delete(listener);
    };
  }

  private notify() {
    this.listeners.forEach((l) => l());
  }

  private setupNetworkListeners() {
    const nav = navigator as any;
    if (nav.connection) {
      nav.connection.addEventListener('change', () => {
        this.notify();
      });
    }
  }

  getNetworkType(): 'wifi' | 'cellular' | 'unknown' {
    const nav = navigator as any;
    if (nav.connection) {
      const type = nav.connection.type;
      if (type === 'wifi' || type === 'ethernet') return 'wifi';
      if (type === 'cellular' || type === 'wimax') return 'cellular';
      // effectiveType check
      if (nav.connection.effectiveType === '4g' || nav.connection.effectiveType === '3g') {
        return type === 'wifi' ? 'wifi' : 'cellular';
      }
    }
    return 'wifi';
  }

  getEstimatedThroughputKbps(): number {
    const nav = navigator as any;
    if (nav.connection && nav.connection.downlink) {
      return Math.round(nav.connection.downlink * 1000);
    }
    return Math.round(this.smoothedThroughputKbps);
  }

  recordThroughputSample(bytes: number, durationMs: number) {
    if (durationMs <= 0 || bytes <= 0) return;
    const sampleKbps = (bytes * 8) / durationMs;
    // Exponential smoothing with alpha = 0.2
    this.smoothedThroughputKbps = 0.8 * this.smoothedThroughputKbps + 0.2 * sampleKbps;
  }

  recordBufferStall() {
    this.bufferStallCount++;
    if (this.bufferStallCount >= 2 && this.settings.qualityMode === 'smart_adaptive') {
      // Step down estimated throughput by 40% to force lower bitrate
      this.smoothedThroughputKbps = Math.max(96, this.smoothedThroughputKbps * 0.6);
      this.bufferStallCount = 0;
      this.notify();
    }
  }

  recordSmoothPlayback() {
    this.bufferStallCount = Math.max(0, this.bufferStallCount - 1);
  }

  /**
   * Translates a quality preset into audio format and bitrate
   */
  static getPresetConfig(preset: QualityPreset): { format: AudioFormat; bitrate: number } {
    switch (preset) {
      case 'data_saver':
        return { format: 'opus', bitrate: 96 };
      case 'standard':
        return { format: 'mp3', bitrate: 192 };
      case 'high':
        return { format: 'mp3', bitrate: 320 };
      case 'original':
      default:
        return { format: 'raw', bitrate: 0 };
    }
  }

  /**
   * Resolves active streaming parameters for next track
   */
  resolveStreamingParams(): {
    format: AudioFormat;
    bitrate: number;
    isTranscoding: boolean;
    reason: string;
  } {
    const networkType = this.getNetworkType();

    // Check mobile data restriction
    if (networkType === 'cellular' && this.settings.restrictMobileData) {
      return {
        format: 'opus',
        bitrate: 64,
        isTranscoding: true,
        reason: 'Mobile Data Restriction (Data Saver 64kbps)',
      };
    }

    if (this.settings.qualityMode === 'manual') {
      const isTranscoding = this.settings.streamingFormat !== 'raw' || this.settings.streamingBitrate > 0;
      return {
        format: this.settings.streamingFormat,
        bitrate: this.settings.streamingBitrate,
        isTranscoding,
        reason: isTranscoding ? `Manual Transcode (${this.settings.streamingBitrate || 'auto'} kbps)` : 'Original Raw Quality',
      };
    }

    // Smart Adaptive mode:
    const preset = networkType === 'wifi' ? this.settings.wifiQualityPreset : this.settings.mobileQualityPreset;
    let config = TranscodingManager.getPresetConfig(preset);

    // Apply throughput safety margin (bitrate <= 50% of usable throughput)
    const throughput = this.getEstimatedThroughputKbps();
    if (throughput < 250) {
      config = { format: 'opus', bitrate: 64 };
    } else if (throughput < 500) {
      config = { format: 'mp3', bitrate: 96 };
    } else if (throughput < 1000 && config.bitrate > 192) {
      config = { format: 'mp3', bitrate: 192 };
    }

    const isTranscoding = config.format !== 'raw' || config.bitrate > 0;
    return {
      format: config.format,
      bitrate: config.bitrate,
      isTranscoding,
      reason: `Smart Adaptive on ${networkType.toUpperCase()} (~${Math.round(throughput)}kbps)`,
    };
  }

  /**
   * Resolves download parameters
   */
  resolveDownloadParams(): {
    format: AudioFormat;
    bitrate: number;
    isTranscoding: boolean;
  } {
    const isTranscoding = this.settings.downloadFormat !== 'raw' || this.settings.downloadBitrate > 0;
    return {
      format: this.settings.downloadFormat,
      bitrate: this.settings.downloadBitrate,
      isTranscoding,
    };
  }
}

export const transcodingManager = new TranscodingManager();
