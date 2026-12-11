import { lyricsIndexService } from '../src/services/lyricsIndexService';
import { Song, LyricsResult } from '../src/types/subsonic';

// Sample test catalogue
const testSongs: Song[] = [
  {
    id: 'track-101',
    title: 'Tum Hi Ho',
    artist: 'Arijit Singh',
    album: 'Aashiqui 2',
    duration: 262,
  },
  {
    id: 'track-102',
    title: 'Shape of You',
    artist: 'Ed Sheeran',
    album: 'Divide',
    duration: 233,
  },
  {
    id: 'track-103',
    title: 'Bohemian Rhapsody',
    artist: 'Queen',
    album: 'A Night at the Opera',
    duration: 354,
  },
  {
    id: 'track-104',
    title: 'Interstellar Theme (Instrumental)',
    artist: 'Hans Zimmer',
    album: 'Interstellar OST',
    duration: 245,
  },
];

const testLyricsMap: Record<string, LyricsResult> = {
  'track-101': {
    songId: 'track-101',
    isSynced: true,
    hasLyrics: true,
    source: 'opensubsonic',
    lines: [
      { time: 15.2, text: 'Hum tere bin ab reh nahi sakte' },
      { time: 21.5, text: 'Tere bina kya wajood mera' },
      { time: 32.1, text: 'Kyun ki tum hi ho ab tum hi ho' },
      { time: 38.4, text: 'Zindagi ab tum hi ho' },
      { time: 46.0, text: 'Chain bhi mera dard bhi' },
      { time: 52.3, text: 'Meri aashiqui ab tum hi ho' },
    ],
  },
  'track-102': {
    songId: 'track-102',
    isSynced: true,
    hasLyrics: true,
    source: 'subsonic',
    plainText: `[00:10.00] The club isn't the best place to find a lover
[00:14.20] So the bar is where I go
[00:18.50] Me and my friends at the table doing shots
[00:22.00] Drinking fast and then we talk slow
[00:25.00] Girl, you know I want your love
[00:28.00] Your love was handmade for somebody like me`,
    lines: [],
  },
  'track-103': {
    songId: 'track-103',
    isSynced: true,
    hasLyrics: true,
    source: 'opensubsonic',
    lines: [
      { time: 1.0, text: 'Is this the real life? Is this just fantasy?' },
      { time: 8.0, text: 'Caught in a landslide, no escape from reality' },
      { time: 15.0, text: 'Open your eyes, look up to the skies and see' },
      { time: 24.0, text: "I'm just a poor boy, I need no sympathy" },
      { time: 30.0, text: "Because I'm easy come, easy go, little high, little low" },
    ],
  },
  'track-104': {
    songId: 'track-104',
    isSynced: false,
    hasLyrics: false,
    source: 'none',
    lines: [],
  },
};

async function runTests() {
  console.log('=== LYRICS-BASED SONG SEARCH TEST SUITE ===\n');
  let passed = 0;
  let failed = 0;

  function assert(condition: boolean, desc: string, detail?: string) {
    if (condition) {
      console.log(`✅ [PASS] ${desc}`);
      passed++;
    } else {
      console.error(`❌ [FAIL] ${desc} ${detail ? `-> ${detail}` : ''}`);
      failed++;
    }
  }

  // Populate mock index
  for (const song of testSongs) {
    const lyr = testLyricsMap[song.id];
    await lyricsIndexService.indexSongLyrics(song, lyr);
  }

  // Scenario 1: Searching for a song's exact title
  const r1 = lyricsIndexService.searchLyrics('Tum Hi Ho');
  assert(r1.length > 0 && r1[0].songId === 'track-101', 'Scenario 1: Exact title search', `Found: ${r1[0]?.song?.title}`);

  // Scenario 2: Searching for a distinctive lyric from the beginning
  const r2 = lyricsIndexService.searchLyrics('Hum tere bin ab reh nahi sakte');
  assert(
    r2.length > 0 && r2[0].songId === 'track-101' && r2[0].matchType === 'exact_phrase',
    'Scenario 2: Distinctive lyric from beginning',
    `Snippet: ${r2[0]?.snippet}`
  );

  // Scenario 3: Searching for a line from the middle of a verse
  const r3 = lyricsIndexService.searchLyrics('table doing shots drinking fast');
  assert(
    r3.length > 0 && r3[0].songId === 'track-102',
    'Scenario 3: Line from middle of verse in Shape of You',
    `Matched line: ${r3[0]?.matchedLine}`
  );

  const r3b = lyricsIndexService.searchLyrics('zindagi ab tum hi ho');
  assert(
    r3b.length > 0 && r3b[0].songId === 'track-101',
    'Scenario 3b: Middle verse line from Tum Hi Ho',
    `Matched line: ${r3b[0]?.matchedLine}`
  );

  // Scenario 4: Searching with different capitalization and punctuation
  const r4a = lyricsIndexService.searchLyrics('cAuGhT iN a LaNdSlIdE, nO eScApE from reality!!!');
  assert(
    r4a.length > 0 && r4a[0].songId === 'track-103',
    'Scenario 4a: Crazy capitalization and exclamation marks',
    `Song: ${r4a[0]?.song?.title}`
  );

  const r4b = lyricsIndexService.searchLyrics("IS THIS JUST FANTASY???");
  assert(
    r4b.length > 0 && r4b[0].songId === 'track-103',
    'Scenario 4b: Uppercase with question marks',
    `Snippet: ${r4b[0]?.snippet}`
  );

  // Scenario 5: Searching when some songs have no lyrics
  const r5 = lyricsIndexService.searchLyrics('Interstellar');
  // Instrumental song has no lyrics, so lyrics search returns 0 (will be caught by Navidrome title search3)
  assert(
    r5.length === 0,
    'Scenario 5: Song without lyrics gracefully ignored by lyrics search without error',
    `Count: ${r5.length}`
  );

  // Scenario 6: Searching after the lyrics index has been refreshed
  await lyricsIndexService.indexSongLyrics(testSongs[0], testLyricsMap['track-101']);
  const r6 = lyricsIndexService.searchLyrics('aashiqui ab tum hi ho');
  assert(
    r6.length > 0 && r6[0].songId === 'track-101',
    'Scenario 6: Search after index refresh',
    `Snippet: ${r6[0]?.snippet}`
  );

  // Scenario 7: Selecting a result and verifying that the correct track ID is preserved
  const selectedResult = r3[0];
  assert(
    selectedResult.songId === 'track-102' && selectedResult.song.id === 'track-102',
    'Scenario 7: Correct Navidrome track ID preserved on search result',
    `ID: ${selectedResult.song.id}`
  );

  // Scenario 8: Verifying that synced lyrics still display at the correct timestamps
  const doc101 = lyricsIndexService.getDocument('track-101');
  const lineTumHiHo = doc101?.cleanLines.find((l) => l.text.includes('tum hi ho'));
  assert(
    lineTumHiHo !== undefined && Math.abs(lineTumHiHo.time - 32.1) < 0.01,
    'Scenario 8: Synced lyrics timestamps intact',
    `Timestamp: ${lineTumHiHo?.time}s`
  );

  // Scenario 9: Normalization and tokenization robustness
  const normalized = lyricsIndexService.normalizeText("Café, Señor! (Rock 'n' Roll) — 2024");
  assert(
    normalized === "cafe senor rock 'n' roll 2024",
    'Scenario 9: Normalization handles accents, quotes, dashes, punctuation',
    `Normalized: "${normalized}"`
  );

  // Scenario 10: Stop-words prevention (e.g. typing just "the" or "a")
  const stopWordRes = lyricsIndexService.searchLyrics('the');
  assert(
    stopWordRes.length === 0,
    'Scenario 10: Stop word "the" does not match every song in library',
    `Count: ${stopWordRes.length}`
  );

  console.log(`\n========================================`);
  console.log(`Test Results: ${passed} Passed, ${failed} Failed`);
  console.log(`========================================`);

  if (failed > 0) {
    process.exit(1);
  }
}

runTests().catch((err) => {
  console.error('Fatal test error:', err);
  process.exit(1);
});
