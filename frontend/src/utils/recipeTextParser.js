const INGREDIENT_HEADINGS = /^(?:[一二三四五六七八九十\d]+[、.)）]\s*)?(?:食材|用料|主料|辅料|配料|调料|材料)\s*[:：]?\s*(.*)$/i
const STEP_HEADINGS = /^(?:[一二三四五六七八九十\d]+[、.)）]\s*)?(?:烹饪步骤|详细步骤|制作方法|步骤|做法)\s*[:：]?\s*(.*)$/i
const NOTE_HEADINGS = /^(?:[一二三四五六七八九十\d]+[、.)）]\s*)?(?:小贴士|贴士|心得|tips|备注|注意)\s*[:：]?\s*(.*)$/i
const STEP_PREFIX = /^(?:\d{1,2}\s*[.、)）]|[①②③④⑤⑥⑦⑧⑨⑩]|第\s*[一二三四五六七八九十\d]+\s*步)\s*/
const AMOUNT_UNIT = '(?:千克|公斤|kg|克|g|斤|两|毫升|ml|升|l|汤匙|茶匙|勺|匙|个|颗|只|条|根|片|瓣|块|段|盒|袋|罐|碗|杯|把|撮|滴)'
const AMOUNT_PATTERN = new RegExp(`^(.{1,30}?)(\\d+(?:\\.\\d+)?\\s*${AMOUNT_UNIT})(?:\\s|$|[，,、；;（(])`, 'i')
const QUALITATIVE_AMOUNT = /^(.*?)(适量|少许|若干|半个|半勺|半匙|半片|半块|半根|半瓣)$/

function cleanLine(value) {
  return String(value || '')
    .replace(/\u3000/g, ' ')
    .replace(/[：﹕]/g, ':')
    .replace(/[，]/g, '，')
    .replace(/\s+/g, ' ')
    .trim()
}

function cleanLines(rawText) {
  return String(rawText || '')
    .replace(/\r\n?/g, '\n')
    .replace(/\u00a0/g, ' ')
    .split('\n')
    .map(cleanLine)
    .filter((line) => line && !/^[\-=＝_—–~·•*#]{3,}$/.test(line))
}

function stripListPrefix(value) {
  return cleanLine(value).replace(/^(?:[-*•·]|\d{1,2}\s*[.、)）]|[①②③④⑤⑥⑦⑧⑨⑩])\s*/, '').trim()
}

function findTitle(lines, rawText) {
  const named = String(rawText || '').match(/(?:菜名|名称)\s*[:：]\s*([^\n，,；;]{1,60})/i)
  if (named) return cleanLine(named[1]).slice(0, 60)
  const bracketed = String(rawText || '').match(/[【\[]\s*([^】\]\n]{1,60})\s*[】\]]|《\s*([^》\n]{1,60})\s*》/)
  if (bracketed) return cleanLine(bracketed[1] || bracketed[2]).slice(0, 60)

  return lines.find((line) => {
    const text = stripListPrefix(line)
    return text.length > 0
      && text.length <= 30
      && !INGREDIENT_HEADINGS.test(text)
      && !STEP_HEADINGS.test(text)
      && !NOTE_HEADINGS.test(text)
      && !/^(?:用时|耗时|时间|难度)\s*:/.test(text)
      && !STEP_PREFIX.test(text)
  }) || ''
}

function findCookTime(text) {
  const match = String(text || '').match(/(?:用时|耗时|时间)\s*[:：]?\s*(\d+(?:\.\d+)?)\s*(分钟|分|小时|h)/i)
  if (!match) return null
  const number = Number(match[1])
  if (!Number.isFinite(number) || number <= 0) return null
  const minutes = /小时|h/i.test(match[2]) ? Math.round(number * 60) : Math.round(number)
  return Math.min(1440, Math.max(1, minutes))
}

function findDifficulty(text) {
  const match = String(text || '').match(/难度[^\n，,；;]{0,20}/i)
  const value = match ? match[0] : ''
  if (/较易/.test(value)) return 2
  if (/较难/.test(value)) return 4
  if (/困难/.test(value)) return 5
  if (/简单|新手|快手/.test(value)) return 1
  return 3
}

function splitIngredientLine(line) {
  const text = stripListPrefix(line)
  if (!text || /^(?:食材|用料|主料|辅料|配料|调料|材料)\s*:?$/i.test(text)) return []
  return text.split(/[、，,；;]+/).map((item) => item.trim()).filter(Boolean)
}

function parseIngredient(value) {
  const text = stripListPrefix(value).replace(/[。.!！]$/, '').trim()
  if (!text || text.length > 60) return null
  const colon = text.match(/^(.{1,30}?)\s*[:：]\s*(.{1,20})$/)
  if (colon) {
    const name = cleanLine(colon[1])
    const amount = cleanLine(colon[2])
    if (name && amount) return { name, amount }
  }
  const amountMatch = text.match(AMOUNT_PATTERN)
  if (amountMatch) {
    return { name: cleanLine(amountMatch[1]), amount: cleanLine(amountMatch[2]) }
  }
  const qualitativeMatch = text.match(QUALITATIVE_AMOUNT)
  if (qualitativeMatch && cleanLine(qualitativeMatch[1])) {
    return { name: cleanLine(qualitativeMatch[1]), amount: qualitativeMatch[2] }
  }
  if (/^[\u4e00-\u9fa5a-zA-Z][\u4e00-\u9fa5a-zA-Z0-9()（）\- ]{0,29}$/.test(text)) {
    return { name: text, amount: '' }
  }
  return null
}

function parseStep(value) {
  const description = stripListPrefix(value).replace(STEP_PREFIX, '').trim()
  if (!description) return null
  const match = description.match(/(\d+)\s*(小时|分钟|分|秒钟|秒)/)
  let totalSeconds = 0
  if (match) {
    const number = Number(match[1])
    if (/小时/.test(match[2])) totalSeconds = number * 3600
    else if (/分钟|分/.test(match[2])) totalSeconds = number * 60
    else totalSeconds = number
  }
  totalSeconds = Math.min(86400, totalSeconds)
  return {
    description,
    timerMinutes: totalSeconds ? Math.floor(totalSeconds / 60) : '',
    timerSecondPart: totalSeconds ? totalSeconds % 60 : ''
  }
}

function uniqueIngredients(items) {
  const seen = new Set()
  return items.filter((item) => {
    const key = item.name.replace(/\s+/g, '').toLowerCase()
    if (!key || seen.has(key)) return false
    seen.add(key)
    return true
  })
}

export function parseRecipeText(rawText) {
  const source = String(rawText || '')
  const lines = cleanLines(source)
  const title = findTitle(lines, source)
  const ingredientLines = []
  const stepLines = []
  const noteLines = []
  const unclassifiedLines = []
  let section = ''
  let firstNumberedStepIndex = -1

  lines.forEach((line, index) => {
    const ingredientHeading = line.match(INGREDIENT_HEADINGS)
    const stepHeading = line.match(STEP_HEADINGS)
    const noteHeading = line.match(NOTE_HEADINGS)
    if (ingredientHeading) {
      section = 'ingredients'
      if (ingredientHeading[1]) ingredientLines.push(ingredientHeading[1])
      return
    }
    if (stepHeading) {
      section = 'steps'
      if (stepHeading[1]) stepLines.push(stepHeading[1])
      return
    }
    if (noteHeading) {
      section = 'notes'
      if (noteHeading[1]) noteLines.push(noteHeading[1])
      return
    }
    if (STEP_PREFIX.test(line) && firstNumberedStepIndex < 0) firstNumberedStepIndex = index
    if (section === 'ingredients') ingredientLines.push(line)
    else if (section === 'steps') stepLines.push(line)
    else if (section === 'notes') noteLines.push(line)
    else unclassifiedLines.push({ line, index })
  })

  const hasExplicitSteps = stepLines.length > 0 || lines.some((line) => STEP_HEADINGS.test(line))
  const numberedUnclassifiedSteps = unclassifiedLines.filter((item) => STEP_PREFIX.test(item.line)).map((item) => item.line)
  const rawIngredientLines = ingredientLines.length
    ? ingredientLines
    : firstNumberedStepIndex >= 0
      ? unclassifiedLines.filter((item) => item.index < firstNumberedStepIndex).map((item) => item.line)
      : []
  const rawStepLines = hasExplicitSteps ? stepLines : numberedUnclassifiedSteps
  const ingredientValues = rawIngredientLines
    .filter((line) => cleanLine(stripListPrefix(line)) !== title)
    .filter((line) => !/^(?:用时|耗时|时间|难度)\s*:/.test(cleanLine(line)))
    .reduce((values, line) => values.concat(splitIngredientLine(line)), [])
  const ingredients = uniqueIngredients(ingredientValues.map(parseIngredient).filter(Boolean))
  const steps = rawStepLines.map(parseStep).filter(Boolean)

  return {
    title,
    cookTime: findCookTime(source),
    difficulty: findDifficulty(source),
    ingredients,
    steps: steps.length ? steps : [],
    notes: noteLines.join('\n').trim()
  }
}
