const mineflayer = require('mineflayer')

const host = process.env.HOST
const port = Number(process.env.PORT || 25577)
const target = process.env.TARGET === undefined ? 'game' : process.env.TARGET
const staySeconds = Number(process.env.STAY_SECONDS || 5)
const startedAt = Date.now()

function say (event, detail) {
  const line = { t: ((Date.now() - startedAt) / 1000).toFixed(1), event }
  if (detail !== undefined) line.detail = detail
  console.log(JSON.stringify(line))
}

const bot = mineflayer.createBot({
  host,
  port,
  username: process.env.NAME || 'MarmotBot',
  auth: 'offline',
  version: process.env.VERSION,
  fakeHost: process.env.FAKE_HOST || undefined
})

let logins = 0
let asked = false

bot.on('login', () => {
  logins++
  say('login', logins)
  if (logins >= 2) {
    say('switched')
    setTimeout(() => {
      say('quit')
      bot.quit()
    }, staySeconds * 1000)
  }
})

bot.on('spawn', () => {
  say('spawn')
  if (!asked && target !== '') {
    asked = true
    setTimeout(() => {
      say('command', '/server ' + target)
      bot.chat('/server ' + target)
    }, 3000)
  }
})

bot.on('actionBar', (message) => say('actionbar', message.toString()))
bot._client.on('action_bar', (packet) => say('actionbar', text(packet.text)))

function text (component) {
  if (component === undefined || component === null) return ''
  if (typeof component === 'string') {
    try {
      return text(JSON.parse(component))
    } catch (error) {
      return component
    }
  }
  if (component.type && component.value !== undefined) return text(component.value)
  if (Array.isArray(component)) return component.map(text).join('')
  let out = component.text !== undefined ? text(component.text) : ''
  if (component.extra) out += text(component.extra)
  return out
}
bot.on('messagestr', (message, position) => {
  if (position !== 'game_info') say('message', message)
})
bot.on('kicked', (reason) => say('kicked', typeof reason === 'string' ? reason : JSON.stringify(reason)))
bot.on('error', (error) => say('error', String(error)))
bot.on('end', (reason) => {
  say('end', reason)
  process.exit(logins >= 2 ? 0 : 1)
})

setTimeout(() => {
  say('timeout')
  process.exit(1)
}, Number(process.env.TIMEOUT_SECONDS || 360) * 1000)
