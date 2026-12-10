import type { Group, LeaderboardEntry, MemberStatus, UnitPref } from '../lib/types'
import { ACTIVITY_EMOJI, ACTIVITY_LABELS } from '../lib/types'
import Avatar from './Avatar'
import { formatDate } from '../lib/dates'
import {
  formatElapsedShort,
  formatWeight,
  isLiveCheckIn,
  timeAgo,
} from '../lib/units'
import { formatLbsBack, leaderEntry, sortLeaderboard } from '../lib/race'

interface Props {
  group: Group
  entries: LeaderboardEntry[]
  statusByUser: Record<string, MemberStatus>
  weighedInThisPeriod: Set<string>
  unitPref: UnitPref
  userId: string
}

function formatLost(entry: LeaderboardEntry, metric: string, unitPref: UnitPref): string {
  // No weigh-in yet: a dash, never zero (plan §5).
  if (metric === 'percent') {
    if (entry.percent_lost == null) return '—'
    const sign = entry.percent_lost > 0 ? '−' : entry.percent_lost < 0 ? '+' : ''
    return `${sign}${Math.abs(entry.percent_lost).toFixed(1)}%`
  }
  if (entry.lost_kg == null) return '—'
  const lostDisplay = entry.lost_kg * (unitPref === 'kg' ? 1 : 2.20462)
  const sign = lostDisplay > 0 ? '−' : lostDisplay < 0 ? '+' : ''
  return `${sign}${Math.abs(lostDisplay).toFixed(1)} ${unitPref}`
}

/** Live status badges for one member (plan §5/§6b). */
function StatusBadges({ status }: { status: MemberStatus | undefined }) {
  if (!status) return null
  const badges: string[] = []
  if (status.last_check_in_activity && isLiveCheckIn(status.last_check_in_at)) {
    const activityText =
      status.last_check_in_activity === 'custom' && status.last_check_in_custom_label
        ? status.last_check_in_custom_label
        : ACTIVITY_LABELS[status.last_check_in_activity]
    badges.push(
      `${ACTIVITY_EMOJI[status.last_check_in_activity]} ${activityText} · ${timeAgo(status.last_check_in_at as string)}`,
    )
  }
  if (status.fasting_since) {
    badges.push(`⏱️ Fasting ${formatElapsedShort(status.fasting_since)}`)
  }
  if (badges.length === 0) return null
  return (
    <div>
      {badges.map((b) => (
        <span key={b} className="badge accent">
          {b}
        </span>
      ))}
    </div>
  )
}

/**
 * Leaderboard (plan §5), presentational: rows are pre-sorted by the
 * group's ranking metric. Ranked by percent or lbs; members with no
 * weigh-in sit at the bottom with a dash; weight gain shows negative.
 */
export default function Leaderboard({
  group,
  entries,
  statusByUser,
  weighedInThisPeriod,
  unitPref,
  userId,
}: Props) {
  const metric = group.ranking_metric
  const sorted = sortLeaderboard(entries, metric)
  const leader = leaderEntry(sorted)

  if (sorted.length === 0) return <p className="muted">No members yet.</p>

  return (
    <div>
      {sorted.map((entry) => {
        const hasWeighIn = entry.percent_lost != null || entry.lost_kg != null
        // Use the view's rank so the row matches the your-rank card; the
        // view ranks nulls last, so only use it when there is a weigh-in.
        const rank = hasWeighIn
          ? metric === 'percent'
            ? entry.rank_percent
            : entry.rank_lbs
          : null
        const missed =
          hasWeighIn && !weighedInThisPeriod.has(entry.user_id) && group.status !== 'finished'
        // Total lost in the member's display unit. Shown next to the %
        // when the board ranks by % (when it ranks by lbs, the main
        // number already is the total lost).
        const totalLost =
          entry.lost_kg == null
            ? null
            : entry.lost_kg * (unitPref === 'kg' ? 1 : 2.20462)
        return (
          <div key={entry.user_id} className="leader-row">
            <div className="leader-rank">{rank ?? '—'}</div>
            <Avatar name={entry.display_name} avatarUrl={entry.avatar_url} size={40} />
            <div className="leader-main">
              <div className="leader-name">
                {entry.display_name}
                {entry.user_id === userId ? ' (you)' : ''}
                {group.winner_id === entry.user_id && (
                  <span className="badge accent">Winner</span>
                )}
              </div>
              <div className="leader-sub">
                {formatLost(entry, metric, unitPref)}
                {metric === 'percent' && totalLost != null && (
                  <span>
                    {' '}
                    · {totalLost > 0 ? '−' : totalLost < 0 ? '+' : ''}
                    {Math.abs(totalLost).toFixed(1)} {unitPref} total
                  </span>
                )}
                {entry.latest_weight_kg != null && (
                  <span> · now {formatWeight(entry.latest_weight_kg, unitPref)}</span>
                )}
                {(() => {
                  const back = formatLbsBack(entry, leader, metric, unitPref)
                  return back != null ? <span> · {back}</span> : null
                })()}
                {entry.goal_percent != null && (
                  <span>
                    {' '}
                    · goal −{entry.goal_percent.toFixed(1)}%
                    {entry.progress_to_goal != null && entry.percent_lost != null && (
                      <span> · {Math.round(entry.progress_to_goal * 100)}% there</span>
                    )}
                  </span>
                )}
                {entry.glp1_medication && (
                  <span> · On {entry.glp1_medication}</span>
                )}
              </div>
              <div className="leader-sub">
                {entry.start_weight_kg != null ? (
                  <span>
                    Start {formatWeight(entry.start_weight_kg, unitPref)}
                    {entry.latest_recorded_at
                      ? ` · Last weigh-in ${formatDate(entry.latest_recorded_at.slice(0, 10))}`
                      : ''}
                  </span>
                ) : (
                  'No weigh-in yet'
                )}
                {missed && <span> · missed this period</span>}
              </div>
              <StatusBadges status={statusByUser[entry.user_id]} />
              {/* Race to the finish line: progress from start weight
                  toward goal weight, with a FINISH marker at the goal end.
                  The rank list above stays — this is the same board read
                  as a race. */}
              {entry.goal_percent != null &&
                entry.progress_to_goal != null &&
                entry.start_weight_kg != null && (
                  <div className="goal-progress" style={{ marginTop: 8 }}>
                    <div className="goal-label">
                      <span>Start {formatWeight(entry.start_weight_kg, unitPref)}</span>
                      <span>
                        🏁 FINISH{' '}
                        {formatWeight(
                          entry.start_weight_kg * (1 - entry.goal_percent / 100),
                          unitPref,
                        )}
                      </span>
                    </div>
                    <div className="progress-track">
                      <div
                        className="progress-fill"
                        style={{
                          width: `${Math.round(
                            Math.min(1, Math.max(0, entry.progress_to_goal)) * 100,
                          )}%`,
                        }}
                      />
                    </div>
                  </div>
                )}
            </div>
          </div>
        )
      })}
    </div>
  )
}
