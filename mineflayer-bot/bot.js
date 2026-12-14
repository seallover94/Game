// Simple Mineflayer bot with Baritone-style pathfinding, driven by chat commands.
// Usage: node bot.js [host] [port] [username]
const mineflayer = require('mineflayer')
const { pathfinder, Movements, goals } = require('mineflayer-pathfinder')
const smoothLook = require('./smoothLook')
const { GoalNear, GoalFollow, GoalBlock } = goals

const [host = 'localhost', port = '25565', username = 'Bot'] = process.argv.slice(2)

const bot = mineflayer.createBot({ host, port: Number(port), username }) // offline-mode server
bot.loadPlugin(pathfinder)

bot.once('spawn', () => {
  smoothLook(bot)
  bot.pathfinder.setMovements(new Movements(bot))
  bot.chat('Hi! Commands: come, follow, stop, goto x y z, mine <block>, pos')
})

bot.on('chat', async (player, message) => {
  if (player === bot.username) return
  const [cmd, ...args] = message.trim().split(/\s+/)
  const target = bot.players[player]?.entity

  try {
    switch (cmd) {
      case 'come':
        if (!target) return bot.chat("I can't see you.")
        bot.pathfinder.setGoal(new GoalNear(target.position.x, target.position.y, target.position.z, 1))
        break
      case 'follow':
        if (!target) return bot.chat("I can't see you.")
        bot.pathfinder.setGoal(new GoalFollow(target, 2), true)
        break
      case 'stop':
        bot.pathfinder.setGoal(null)
        bot.chat('Stopped.')
        break
      case 'goto': {
        const [x, y, z] = args.map(Number)
        if ([x, y, z].some(Number.isNaN)) return bot.chat('Usage: goto x y z')
        await bot.pathfinder.goto(new GoalBlock(x, y, z))
        bot.chat('Arrived.')
        break
      }
      case 'mine': {
        const type = bot.registry.blocksByName[args[0]]
        if (!type) return bot.chat(`Unknown block: ${args[0]}`)
        const block = bot.findBlock({ matching: type.id, maxDistance: 64 })
        if (!block) return bot.chat(`No ${args[0]} nearby.`)
        const p = block.position
        await bot.pathfinder.goto(new GoalNear(p.x, p.y, p.z, 1))
        await bot.dig(block)
        bot.chat(`Mined ${args[0]}.`)
        break
      }
      case 'pos': {
        const p = bot.entity.position.floored()
        bot.chat(`I'm at ${p.x} ${p.y} ${p.z}`)
        break
      }
    }
  } catch (err) {
    bot.chat(`Error: ${err.message}`)
  }
})

bot.on('kicked', (reason) => console.log('Kicked:', reason))
bot.on('error', (err) => console.log('Error:', err))
