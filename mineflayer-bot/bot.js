// Mineflayer bot with Baritone-style pathfinding, smooth movement, and a web control panel.
// Usage: node bot.js [host] [port] [username] [webPort]
const path = require('path')
const fs = require('fs')
const crypto = require('crypto')
const http = require('http')
const express = require('express')
const { Server } = require('socket.io')
const mineflayer = require('mineflayer')
const { pathfinder, Movements, goals } = require('mineflayer-pathfinder')
const smoothLook = require('./smoothLook')
const { GoalNear, GoalFollow, GoalBlock } = goals

const [host = 'localhost', port = '25565', username = 'Bot', webPort = '3000'] = process.argv.slice(2)

const bot = mineflayer.createBot({ host, port: Number(port), username }) // offline-mode server
bot.loadPlugin(pathfinder)

// ---------- Web panel ----------
const app = express()
const server = http.createServer(app)
// The panel is hosted on GitHub Pages and talks to this bot on your own computer.
// Only that site (or this machine) may connect, and only with your secret token.
const PAGES_URL = 'https://seallover94.github.io/Game/mineflayer/'
const ALLOWED_ORIGINS = ['https://seallover94.github.io', `http://localhost:${webPort}`, `http://127.0.0.1:${webPort}`]

// Secret token: generated once, kept in .panel-token (git-ignored). Delete the file to make a new one.
const tokenFile = path.join(__dirname, '.panel-token')
if (!fs.existsSync(tokenFile)) fs.writeFileSync(tokenFile, crypto.randomBytes(24).toString('base64url'), { mode: 0o600 })
const TOKEN = fs.readFileSync(tokenFile, 'utf8').trim()
const tokenOk = (t) => typeof t === 'string' && t.length === TOKEN.length &&
  crypto.timingSafeEqual(Buffer.from(t), Buffer.from(TOKEN))

const io = new Server(server, { cors: { origin: ALLOWED_ORIGINS } })
io.use((socket, next) => {
  const origin = socket.handshake.headers.origin
  if (origin && !ALLOWED_ORIGINS.includes(origin)) return next(new Error('origin not allowed'))
  if (!tokenOk(socket.handshake.auth?.token)) return next(new Error('bad token'))
  next()
})
app.use(express.static(path.join(__dirname, 'public')))
// Listen on this computer only: nothing else on your network can reach the bot.
server.listen(Number(webPort), '127.0.0.1', () => {
  const link = `#port=${webPort}&token=${TOKEN}`
  console.log(`\nOpen your control panel (keep this link private, it contains your token):\n  ${PAGES_URL}${link}\n  or locally: http://localhost:${webPort}/${link}\n`)
})

// Send a line to the web log (and the console).
function log (kind, text) {
  console.log(`[${kind}] ${text}`)
  io.emit('log', { kind, text, time: Date.now() })
}
// The bot "says" something: in-game chat plus the web log.
function say (text) {
  if (bot.entity) bot.chat(text)
  else log('bot', text)
}

// ---------- Smooth walking ----------
function setupMovements () {
  const m = new Movements(bot)
  m.allowFreeMotion = true // walk in straight lines across open ground instead of zig-zagging block by block
  m.allowSprinting = true
  m.allowParkour = true
  m.digCost = 8 // prefer walking around over stopping to dig...
  m.placeCost = 8 // ...or to pillar up
  bot.pathfinder.setMovements(m)
  bot.pathfinder.thinkTimeout = 5000
  bot.pathfinder.tickTimeout = 40 // more path-planning per tick = fewer mid-walk pauses
}

bot.once('spawn', () => {
  smoothLook(bot)
  setupMovements()
  log('system', `Spawned on ${host}:${port} as ${bot.username}`)
  say('Hi! Commands: come, follow, stop, goto x y z, mine <block>, pos')
})

// ---------- Commands (from in-game chat or the website) ----------
const COMMANDS = ['come', 'follow', 'stop', 'goto', 'mine', 'pos']

// Find a player to come to/follow: the one who asked, else the nearest one.
function findPlayer (name) {
  if (name && bot.players[name]?.entity) return bot.players[name].entity
  return bot.nearestEntity((e) => e.type === 'player')
}

async function runCommand (message, player) {
  const [cmd, ...args] = message.trim().split(/\s+/)
  const target = findPlayer(player)

  switch (cmd) {
    case 'come':
      if (!target) return say("I can't see anyone.")
      bot.pathfinder.setGoal(new GoalNear(target.position.x, target.position.y, target.position.z, 1))
      break
    case 'follow':
      if (!target) return say("I can't see anyone.")
      // Range 3 so it doesn't stop-start every time you take a step.
      bot.pathfinder.setGoal(new GoalFollow(target, 3), true)
      say(`Following ${target.username ?? 'you'}.`)
      break
    case 'stop':
      bot.pathfinder.setGoal(null)
      bot.clearControlStates()
      say('Stopped.')
      break
    case 'goto': {
      const [x, y, z] = args.map(Number)
      if ([x, y, z].some(Number.isNaN)) return say('Usage: goto x y z')
      await bot.pathfinder.goto(new GoalBlock(x, y, z))
      say('Arrived.')
      break
    }
    case 'mine': {
      const type = bot.registry.blocksByName[args[0]]
      if (!type) return say(`Unknown block: ${args[0]}`)
      const block = bot.findBlock({ matching: type.id, maxDistance: 64 })
      if (!block) return say(`No ${args[0]} nearby.`)
      const p = block.position
      await bot.pathfinder.goto(new GoalNear(p.x, p.y, p.z, 2))
      await bot.dig(block)
      say(`Mined ${args[0]}.`)
      break
    }
    case 'pos': {
      const p = bot.entity.position.floored()
      say(`I'm at ${p.x} ${p.y} ${p.z}`)
      break
    }
    default:
      return false
  }
  return true
}

async function safeRun (message, player) {
  if (!bot.entity) { say('Not in a world yet.'); return true }
  try {
    return await runCommand(message, player)
  } catch (err) {
    say(`Error: ${err.message}`)
    return true
  }
}

bot.on('chat', (player, message) => {
  log(player === bot.username ? 'bot' : 'chat', `<${player}> ${message}`)
  if (player !== bot.username) safeRun(message, player)
})
bot.on('messagestr', (msg, position) => {
  if (position === 'system' || position === 'game_info') log('server', msg)
})

io.on('connection', (socket) => {
  socket.emit('log', { kind: 'system', text: 'Connected to bot panel.', time: Date.now() })
  socket.emit('commands', COMMANDS)

  // From the website: run it as a command if it is one, otherwise say it in chat.
  socket.on('send', async ({ text, as }) => {
    text = String(text ?? '').slice(0, 256).trim()
    if (!text) return
    const isCommand = COMMANDS.includes(text.split(/\s+/)[0])
    if (isCommand) {
      log('web', `> ${text}`)
      await safeRun(text, as)
    } else {
      say(text)
    }
  })
})

// Live status for the panel, twice a second.
setInterval(() => {
  if (!bot.entity) return
  const p = bot.entity.position
  io.emit('status', {
    pos: [p.x, p.y, p.z].map((n) => Math.floor(n)),
    health: bot.health,
    food: bot.food,
    moving: bot.pathfinder.isMoving(),
    players: Object.keys(bot.players).filter((n) => n !== bot.username)
  })
}, 500)

bot.on('death', () => log('system', 'I died!'))
bot.on('kicked', (reason) => log('system', `Kicked: ${typeof reason === 'string' ? reason : JSON.stringify(reason)}`))
bot.on('end', () => log('system', 'Disconnected from server.'))
bot.on('error', (err) => log('system', `Error: ${err.message}`))
