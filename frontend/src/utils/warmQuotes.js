import {
  FINISH_FIRST_TIME_QUOTES,
  FINISH_GENERAL_QUOTES,
  FINISH_MILESTONE_QUOTES,
  START_EVENING_QUOTES,
  START_GENERAL_QUOTES,
  START_MORNING_QUOTES,
  START_NIGHT_QUOTES,
  START_NOON_QUOTES
} from '../data/warmQuotesData.js'

const FALLBACK_START_QUOTE = '慢慢来，不着急，愿这段烹饪时光温暖又顺利。'
const FALLBACK_FINISH_QUOTE = '辛苦啦，快去好好享用这份亲手做出的美味吧。'

function availableQuotes(quotes) {
  return Array.isArray(quotes)
    ? quotes.filter((quote) => typeof quote === 'string' && quote.trim())
    : []
}

function pickQuote(quotes, fallback) {
  const choices = availableQuotes(quotes)
  if (!choices.length) return fallback
  return choices[Math.floor(Math.random() * choices.length)]
}

function fillTemplate(quote, recipeTitle, cookCount) {
  return String(quote)
    .replace(/\{title\}/g, String(recipeTitle || '这道菜'))
    .replace(/\{count\}/g, String(cookCount || 0))
}

export function getStartCookingQuote() {
  const now = new Date()
  const hour = now.getHours()
  const minute = now.getMinutes()
  let periodQuotes = START_NIGHT_QUOTES

  if (hour >= 5 && hour <= 9) periodQuotes = START_MORNING_QUOTES
  else if (hour >= 10 && hour <= 14) periodQuotes = START_NOON_QUOTES
  else if (hour >= 15 && (hour < 20 || minute < 30)) periodQuotes = START_EVENING_QUOTES

  return pickQuote([...availableQuotes(periodQuotes), ...availableQuotes(START_GENERAL_QUOTES)], FALLBACK_START_QUOTE)
}

export function getFinishCookingQuote(recipeTitle, nextCookCount) {
  const count = Number(nextCookCount) || 0
  let quotes = FINISH_GENERAL_QUOTES

  if (count === 1) quotes = FINISH_FIRST_TIME_QUOTES
  else if (count > 1 && count % 5 === 0) quotes = FINISH_MILESTONE_QUOTES

  return fillTemplate(pickQuote(quotes, FALLBACK_FINISH_QUOTE), recipeTitle, count)
}
