import { avatarColor, initials } from '../lib/avatar'

interface Props {
  name: string
  avatarUrl?: string | null
  size?: number
}

/**
 * Profile picture, or initials in a coloured circle when no photo is set.
 * Used on the leaderboard, members list and profile.
 */
export default function Avatar({ name, avatarUrl, size = 40 }: Props) {
  return (
    <span
      className="avatar"
      style={{
        width: size,
        height: size,
        fontSize: Math.round(size * 0.38),
        background: avatarUrl ? undefined : avatarColor(name),
      }}
      aria-label={name}
    >
      {avatarUrl ? (
        <img src={avatarUrl} alt={name} loading="lazy" />
      ) : (
        initials(name)
      )}
    </span>
  )
}
