// Makes the bot turn its head gradually, like a player moving a mouse, instead of snapping.
// Wraps bot.look so every caller (pathfinder, lookAt, dig, ...) gets smooth turning.
// The returned promise resolves once the bot is actually facing the target.

const TAU = Math.PI * 2
const deg = (d) => (d * Math.PI) / 180

// Shortest signed angle from a to b, in (-PI, PI].
function angleDiff (a, b) {
  let d = (b - a) % TAU
  if (d > Math.PI) d -= TAU
  if (d <= -Math.PI) d += TAU
  return d
}

module.exports = function smoothLook (bot, opts = {}) {
  const {
    ease = 0.35, // fraction of the remaining angle covered each tick (ease-out)
    minStep = deg(3), // never slower than this per tick, so turns finish
    maxStep = deg(35), // cap per tick (~700°/s), like a fast flick
    jitter = deg(0.4), // tiny hand wobble so it doesn't look robotic
    doneAt = deg(1) // close enough to count as "facing it"
  } = opts

  const rawLook = bot.look.bind(bot)
  let target = null // { yaw, pitch }
  let waiters = []

  const step = (remaining) => {
    const size = Math.min(maxStep, Math.max(minStep, Math.abs(remaining) * ease))
    return Math.abs(remaining) <= size ? remaining : Math.sign(remaining) * size
  }

  bot.on('physicsTick', () => {
    if (!target) return
    const dy = angleDiff(bot.entity.yaw, target.yaw)
    const dp = target.pitch - bot.entity.pitch

    if (Math.abs(dy) < doneAt && Math.abs(dp) < doneAt) {
      rawLook(target.yaw, target.pitch, true)
      target = null
      const w = waiters; waiters = []
      w.forEach((resolve) => resolve())
      return
    }

    const wobble = () => (Math.random() - 0.5) * 2 * jitter
    const pitch = Math.max(-Math.PI / 2, Math.min(Math.PI / 2, bot.entity.pitch + step(dp) + wobble()))
    rawLook(bot.entity.yaw + step(dy) + wobble(), pitch, true)
  })

  bot.look = (yaw, pitch) => {
    target = { yaw, pitch }
    return new Promise((resolve) => waiters.push(resolve))
  }

  // When idle, glance at the nearest player now and then, like a real player would.
  setInterval(() => {
    if (bot.pathfinder?.isMoving() || bot.targetDigBlock || target) return
    const p = bot.nearestEntity((e) => e.type === 'player')
    if (p && p.position.distanceTo(bot.entity.position) < 12 && Math.random() < 0.6) {
      bot.lookAt(p.position.offset(0, p.height * 0.9, 0)).catch(() => {})
    }
  }, 1500).unref()
}
