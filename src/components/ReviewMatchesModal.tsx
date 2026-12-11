import React from 'react';
import { usePlayer } from '../context/PlayerContext';
import { X, Check, Sparkles, AlertCircle, Plus, Music } from 'lucide-react';

export const ReviewMatchesModal: React.FC = () => {
  const {
    showReviewModal,
    setShowReviewModal,
    pendingReviewMatches,
    approveReviewCandidate,
    dismissReviewCandidate,
  } = usePlayer();

  if (!showReviewModal) return null;

  return (
    <div className="fixed inset-0 z-50 bg-black/80 backdrop-blur-sm flex items-center justify-center p-4">
      <div className="bg-[#161622] border border-white/10 rounded-2xl w-full max-w-lg max-h-[85vh] flex flex-col shadow-2xl text-white">
        <div className="flex items-center justify-between p-4 border-b border-white/10">
          <div className="flex items-center gap-2.5">
            <div className="p-2 bg-amber-500/15 rounded-xl text-amber-400">
              <Sparkles className="w-4 h-4" />
            </div>
            <div>
              <h3 className="text-sm font-bold">Review Recommendation Matches</h3>
              <p className="text-[11px] text-neutral-400">
                Low-confidence matches (50%–74%) held for your review
              </p>
            </div>
          </div>
          <button
            onClick={() => setShowReviewModal(false)}
            className="p-1.5 text-neutral-400 hover:text-white rounded-lg"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        <div className="flex-1 overflow-y-auto p-4 space-y-3">
          {pendingReviewMatches.length === 0 ? (
            <div className="text-center py-12 text-neutral-400 text-xs">
              <AlertCircle className="w-8 h-8 mx-auto mb-2 text-neutral-500" />
              <p>No pending review candidates.</p>
              <p className="mt-1 text-[11px]">
                High confidence matches (75%+) are automatically added to your queue.
              </p>
            </div>
          ) : (
            pendingReviewMatches.map((cand) => (
              <div
                key={cand.id}
                className="bg-[#111119] border border-white/5 rounded-xl p-3 flex flex-col gap-2"
              >
                <div className="flex items-start justify-between gap-2">
                  <div className="flex items-start gap-2.5">
                    <div className="w-8 h-8 rounded-lg bg-neutral-800 flex items-center justify-center shrink-0 mt-0.5">
                      <Music className="w-4 h-4 text-purple-400" />
                    </div>
                    <div>
                      <h4 className="text-xs font-semibold text-white">
                        {cand.matchedSong?.title || cand.title}
                      </h4>
                      <p className="text-[11px] text-neutral-400">
                        {cand.matchedSong?.artist || cand.artist}
                      </p>
                    </div>
                  </div>

                  <span className="px-2 py-0.5 rounded-full bg-amber-500/20 text-amber-300 text-[10px] font-bold shrink-0">
                    {cand.confidence}% Match
                  </span>
                </div>

                <div className="text-[10px] text-neutral-400 bg-white/5 p-2 rounded-lg">
                  {cand.matchReason}
                </div>

                <div className="flex items-center justify-end gap-2 pt-1">
                  <button
                    onClick={() => dismissReviewCandidate(cand.id)}
                    className="px-3 py-1.5 text-[11px] text-neutral-400 hover:text-white rounded-lg hover:bg-white/5 transition-colors"
                  >
                    Dismiss
                  </button>
                  <button
                    onClick={() => approveReviewCandidate(cand)}
                    className="flex items-center gap-1.5 px-3 py-1.5 bg-purple-600 hover:bg-purple-500 text-white rounded-lg text-[11px] font-semibold transition-all shadow-sm shadow-purple-500/20"
                  >
                    <Plus className="w-3.5 h-3.5" />
                    <span>Add to Queue</span>
                  </button>
                </div>
              </div>
            ))
          )}
        </div>

        <div className="p-3 border-t border-white/10 flex justify-end">
          <button
            onClick={() => setShowReviewModal(false)}
            className="px-4 py-1.5 bg-white/10 hover:bg-white/15 text-white rounded-xl text-xs font-medium"
          >
            Done
          </button>
        </div>
      </div>
    </div>
  );
};
