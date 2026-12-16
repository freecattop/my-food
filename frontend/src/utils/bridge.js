const pendingCalls = new Map()
let sequence = 0
const DEFAULT_TRIAL_MINUTES = 30 * 24 * 60

const MAX_TIMERS = 4

const mockState = {
  plans: [],
  categories: [],
  recipes: [],
  ingredients: [],
  steps: [],
  fridgeItems: [],
  cookingLogs: [],
  selectedPlanId: 0,
  cookingSession: null,
  activeTimers: [],
  pendingImportPreview: null,
  license: { firstInstallAt: Date.now(), permanent: false, activated: false }
}

function nextId() {
  sequence += 1
  return Date.now() + sequence
}

function clone(value) {
  return JSON.parse(JSON.stringify(value))
}

function mockLicenseState() {
  const now = Date.now()
  const license = mockState.license
  const trialExpireAt = license.firstInstallAt + DEFAULT_TRIAL_MINUTES * 60000
  const permanent = license.permanent === true
  const activated = permanent || Number(license.licenseExpireAt || 0) > now
  const status = permanent ? 'permanent' : activated ? 'licensed' : now < trialExpireAt ? 'trial' : 'expired'
  const expiresAt = permanent ? 0 : activated ? license.licenseExpireAt : trialExpireAt
  return {
    status,
    deviceCode: 'BF8A-92C1-4E0D',
    rawDeviceId: 'BF8A92C14E0D',
    firstInstallAt: license.firstInstallAt,
    trialExpireAt,
    licenseExpireAt: Number(license.licenseExpireAt || 0),
    remainingDays: permanent ? 0 : Math.max(0, Math.ceil((expiresAt - now) / 86400000)),
    remainingMinutes: permanent ? 0 : Math.max(0, Math.ceil((expiresAt - now) / 60000)),
    activated,
    permanent,
    readOnly: status === 'expired',
    clockTampered: false,
    publicKeyConfigured: true
  }
}

function imageFileUrl(value) {
  if (!value) return ''
  if (/^(data:|blob:|https?:|\/images\/)/.test(value)) return value
  return `/images/${value}`
}

export function imageUrl(value) {
  return imageFileUrl(value)
}

export async function copyText(value) {
  const text = String(value || '')
  if (navigator.clipboard?.writeText) {
    try {
      await navigator.clipboard.writeText(text)
      return
    } catch {
      // Android WebView may not expose clipboard permission; use the DOM fallback below.
    }
  }
  const textarea = document.createElement('textarea')
  textarea.value = text
  textarea.setAttribute('readonly', '')
  textarea.style.position = 'fixed'
  textarea.style.opacity = '0'
  document.body.appendChild(textarea)
  textarea.select()
  const copied = document.execCommand('copy')
  textarea.remove()
  if (!copied) throw new Error('无法访问剪贴板')
}

function createDefaultCategories(planId) {
  ;['未分类', '家常小炒', '汤羹煲仔', '烘焙甜点', '减脂轻食'].forEach((name, index) => {
    mockState.categories.push({ id: nextId(), planId, name, system: index === 0, sortOrder: index })
  })
}

function seedMockBuiltInRecipes(planId) {
  const categoryId = mockState.categories.find((item) => item.planId === planId && item.name === '家常小炒')?.id || 0
  const recipes = [
    {
      title: '番茄炒蛋', cookTime: 10, difficulty: 1,
      ingredients: [['番茄', '2个'], ['鸡蛋', '3个'], ['盐', '少许'], ['白糖', '少许']],
      steps: [['番茄切块，鸡蛋打散后加少许盐。', 0], ['热油炒鸡蛋至凝固，盛出备用。', 60], ['余油下番茄炒出汁，加入白糖和盐调味。', 120], ['倒回鸡蛋翻炒均匀后出锅。', 30]]
    },
    {
      title: '红烧肉', cookTime: 55, difficulty: 3,
      ingredients: [['五花肉', '500克'], ['冰糖', '适量'], ['葱', '适量'], ['姜', '适量'], ['八角', '2个'], ['生抽', '适量'], ['老抽', '少许'], ['料酒', '适量']],
      steps: [['五花肉切块，冷水下锅焯水，撇去血沫后捞出。', 0], ['锅中放冰糖炒出糖色，下肉块翻炒至均匀上色。', 0], ['加入葱姜、八角、生抽、老抽和料酒炒香。', 0], ['加水没过肉，小火炖40分钟后大火收汁。', 2400]]
    },
    {
      title: '蒜蓉西兰花', cookTime: 8, difficulty: 1,
      ingredients: [['西兰花', '1颗'], ['蒜', '3瓣'], ['盐', '少许'], ['蚝油', '少许']],
      steps: [['西兰花掰成小朵，焯水1分钟后捞出沥干。', 60], ['蒜切末，热油爆香蒜末。', 0], ['下西兰花大火翻炒，加入盐和少许蚝油调味，炒1分钟出锅。', 60]]
    },
    {
      title: '可乐鸡翅', cookTime: 25, difficulty: 2,
      ingredients: [['鸡翅', '8个'], ['可乐', '1罐'], ['姜', '适量'], ['生抽', '适量']],
      steps: [['鸡翅两面划刀，焯水或煎至微黄。', 0], ['加入姜片、生抽和可乐，可乐以没过鸡翅为宜。', 0], ['中火煮15分钟后，大火收汁至浓稠。', 900]]
    },
    {
      title: '麻婆豆腐', cookTime: 15, difficulty: 2,
      ingredients: [['嫩豆腐', '1盒'], ['肉末', '100克'], ['豆瓣酱', '1勺'], ['蒜', '2瓣'], ['花椒粉', '少许'], ['葱花', '适量']],
      steps: [['嫩豆腐切块，在淡盐水中焯一下后捞出。', 0], ['炒香豆瓣酱、蒜末和肉末。', 0], ['加水烧开，放入豆腐煮3分钟。', 180], ['勾薄芡，撒花椒粉和葱花后出锅。', 0]]
    }
  ]
  recipes.forEach((recipe) => {
    saveMockRecipe({
      id: 0,
      planId,
      categoryId,
      title: recipe.title,
      coverImage: null,
      cookTime: recipe.cookTime,
      difficulty: recipe.difficulty,
      notes: '',
      ingredients: recipe.ingredients.map(([name, amount]) => ({ name, amount })),
      steps: recipe.steps.map(([description, timerSeconds]) => ({ description, stepImage: null, timerSeconds }))
    })
  })
}

function mockBootstrap() {
  if (mockState.plans.length === 0) {
    const now = Date.now()
    const plan = { id: nextId(), name: '方案一', lastOpenedAt: now, createdAt: now, updatedAt: now }
    mockState.plans.push(plan)
    mockState.selectedPlanId = plan.id
    createDefaultCategories(plan.id)
    seedMockBuiltInRecipes(plan.id)
  }
  const selectedPlanId = mockState.selectedPlanId
  return clone({
    plans: mockState.plans.slice().sort((left, right) => right.lastOpenedAt - left.lastOpenedAt),
    selectedPlanId,
    categories: mockState.categories.filter((item) => item.planId === selectedPlanId),
    recipes: mockState.recipes.filter((item) => item.planId === selectedPlanId).sort((left, right) => right.updatedAt - left.updatedAt)
  })
}

function getMockPlan(planId) {
  const plan = mockState.plans.find((item) => item.id === Number(planId))
  if (!plan) throw new Error('方案不存在')
  return plan
}

function getMockRecipe(recipeId) {
  const recipe = mockState.recipes.find((item) => item.id === Number(recipeId))
  if (!recipe) throw new Error('菜谱不存在')
  return recipe
}

function getMockCategory(categoryId) {
  const category = mockState.categories.find((item) => item.id === Number(categoryId))
  if (!category) throw new Error('分类不存在')
  return category
}

function requiredText(value, fieldName, maxLength = 30) {
  const normalized = String(value || '').trim()
  if (!normalized) throw new Error(`${fieldName}不能为空`)
  if (normalized.length > maxLength) throw new Error(`${fieldName}不能超过${maxLength}字`)
  return normalized
}

function normalizeImage(value) {
  if (!value) return null
  if (String(value).includes('/') && !String(value).startsWith('data:') && !String(value).startsWith('blob:')) throw new Error('图片文件名无效')
  return String(value)
}

function recipeDetail(recipeId) {
  const recipe = getMockRecipe(recipeId)
  return clone({
    recipe,
    ingredients: mockState.ingredients.filter((item) => item.recipeId === recipe.id).sort((left, right) => left.sortOrder - right.sortOrder),
    steps: mockState.steps.filter((item) => item.recipeId === recipe.id).sort((left, right) => left.stepNumber - right.stepNumber),
    cooking: mockState.cookingSession?.recipeId === recipe.id
  })
}

function recordMockCook(recipeId, reviewNote) {
  const recipe = getMockRecipe(recipeId)
  const note = String(reviewNote || '').trim()
  if (note.length > 200) throw new Error('复盘心得不能超过200字')
  const cookedAt = Date.now()
  recipe.cookCount = Number(recipe.cookCount || 0) + 1
  recipe.lastCookedAt = cookedAt
  mockState.cookingLogs.push({ id: nextId(), recipeId: recipe.id, cookedAt, reviewNote: note })
}

function mockCookingStats(planId) {
  getMockPlan(planId)
  const recipes = mockState.recipes.filter((recipe) => recipe.planId === Number(planId))
  const revisitBefore = Date.now() - 30 * 24 * 60 * 60 * 1000
  const topRecipes = recipes
    .filter((recipe) => Number(recipe.cookCount || 0) > 0)
    .sort((left, right) => Number(right.cookCount || 0) - Number(left.cookCount || 0) || Number(right.lastCookedAt || 0) - Number(left.lastCookedAt || 0))
    .slice(0, 5)
  const revisitRecipes = recipes.filter((recipe) => !Number(recipe.cookCount || 0) || !recipe.lastCookedAt || Number(recipe.lastCookedAt) < revisitBefore)
  const titles = new Map(recipes.map((recipe) => [recipe.id, recipe.title]))
  const recentLogs = mockState.cookingLogs
    .filter((log) => titles.has(log.recipeId))
    .sort((left, right) => right.cookedAt - left.cookedAt || right.id - left.id)
    .slice(0, 20)
    .map((log) => ({ ...log, recipeTitle: titles.get(log.recipeId) }))
  return clone({
    totalCookCount: recipes.reduce((total, recipe) => total + Number(recipe.cookCount || 0), 0),
    cookedRecipeCount: recipes.filter((recipe) => Number(recipe.cookCount || 0) > 0).length,
    totalRecipeCount: recipes.length,
    topRecipes,
    revisitRecipes,
    recentLogs
  })
}

function mockTimerRemaining(timer, now = Date.now()) {
  if (!timer) return 0
  if (timer.status === 'running') {
    const remaining = Math.max(0, timer.endsAt - now)
    if (remaining === 0) {
      timer.status = 'completed'
      timer.endsAt = 0
      timer.remainingWhenPaused = 0
    }
    return remaining
  }
  if (timer.status === 'paused') return Number(timer.remainingWhenPaused || 0)
  return 0
}

function allocateMockTimerSlot(recipeId, stepId) {
  if (recipeId > 0 && stepId) {
    const existing = mockState.activeTimers.find((item) => item.recipeId === recipeId && item.stepId === stepId)
    if (existing) return existing.id
  }
  const used = new Set(mockState.activeTimers.map((item) => item.id))
  for (let slot = 1; slot <= MAX_TIMERS; slot += 1) {
    if (!used.has(slot)) return slot
  }
  throw new Error(`最多同时开启 ${MAX_TIMERS} 个炉灶倒计时，请先关闭或取消一个`)
}

function findMockTargetTimer(timerId) {
  const id = Number(timerId || 0)
  if (id > 0) return mockState.activeTimers.find((item) => item.id === id) || null
  return mockState.activeTimers.find((item) => item.status !== 'completed') || mockState.activeTimers[0] || null
}

function mockCookingState() {
  const now = Date.now()
  const timers = mockState.activeTimers
    .slice()
    .sort((left, right) => left.id - right.id)
    .map((timer) => {
      const remainingMillis = mockTimerRemaining(timer, now)
      return { ...timer, remainingMillis }
    })

  let primary = null
  for (const timer of timers) {
    if (!primary) {
      primary = timer
    } else if (timer.status === 'completed' && primary.status !== 'completed') {
      primary = timer
    } else if (timer.status === 'running' && primary.status !== 'completed'
      && (primary.status !== 'running' || timer.endsAt < primary.endsAt)) {
      primary = timer
    }
  }

  return clone({
    session: mockState.cookingSession,
    recipeDetail: mockState.cookingSession ? recipeDetail(mockState.cookingSession.recipeId) : null,
    checkedIngredientIds: mockState.cookingSession?.checkedIngredientIdsJson || [],
    completedStepIds: mockState.cookingSession?.completedStepIdsJson || [],
    timers,
    activeTimer: primary,
    remainingMillis: primary ? primary.remainingMillis : 0,
    permissions: { notificationGranted: true, exactAlarmGranted: true }
  })
}

function requireMockCookingSession() {
  if (!mockState.cookingSession) throw new Error('当前没有进行中的制作')
  return mockState.cookingSession
}

function normalizeCookTime(value) {
  if (value === null || value === undefined || value === '') return null
  const cookTime = Number(value)
  if (!Number.isInteger(cookTime) || cookTime < 1 || cookTime > 1440) throw new Error('用时需在1至1440分钟之间')
  return cookTime
}

function normalizeDifficulty(value) {
  const difficulty = Number(value || 3)
  if (!Number.isInteger(difficulty) || difficulty < 1 || difficulty > 5) throw new Error('难度值无效')
  return difficulty
}

function normalizeIngredients(items) {
  return (items || []).reduce((result, item) => {
    const name = String(item?.name || '').trim()
    if (name) result.push({ name, amount: String(item?.amount || '').trim() })
    return result
  }, [])
}

function normalizeFridgeName(value) {
  let name = requiredText(value, '食材名称', 30).replace(/\s+/g, '').toLowerCase()
  const aliases = { 西红柿: '番茄', 蕃茄: '番茄', 小青菜: '青菜', 白菜: '青菜', 大葱: '葱', 生姜: '姜', 蒜头: '蒜' }
  return aliases[name] || name
}

function fridgeNames(planId) {
  return mockState.fridgeItems.filter((item) => item.planId === Number(planId)).map((item) => item.name)
}

function ingredientMatches(left, right) {
  const first = normalizeFridgeName(left)
  const second = normalizeFridgeName(right)
  return first === second || first.includes(second) || second.includes(first)
}

function mockFridgeRecommendations(planId) {
  getMockPlan(planId)
  const names = fridgeNames(planId)
  const values = mockState.recipes.filter((recipe) => recipe.planId === Number(planId)).map((recipe) => {
    const ingredients = mockState.ingredients.filter((item) => item.recipeId === recipe.id).sort((left, right) => left.sortOrder - right.sortOrder)
    const missingIngredients = ingredients.filter((item) => !names.some((name) => ingredientMatches(item.name, name)))
    return { recipe: clone(recipe), menuType: mockRecipeType(recipe), ingredients: clone(ingredients), matchedCount: ingredients.length - missingIngredients.length, totalCount: ingredients.length, complete: missingIngredients.length === 0, missingIngredients: clone(missingIngredients) }
  })
  return values.sort((left, right) => {
    const leftRate = left.totalCount ? left.matchedCount / left.totalCount : 0
    const rightRate = right.totalCount ? right.matchedCount / right.totalCount : 0
    return rightRate - leftRate || right.matchedCount - left.matchedCount || Number(left.recipe.cookTime || 30) - Number(right.recipe.cookTime || 30)
  })
}

function mockBlindBox(payload) {
  const all = mockFridgeRecommendations(payload.planId)
  const max = Number(payload.maxCookTimeMinutes || 0)
  let candidates = all.filter((item) => !max || (item.recipe.cookTime && item.recipe.cookTime <= max))
  const withoutPrevious = candidates.filter((item) => item.recipe.id !== Number(payload.excludeRecipeId || 0))
  if (withoutPrevious.length) candidates = withoutPrevious
  if (!candidates.length) throw new Error('没有符合条件的菜谱，请放宽制作时间后重试')
  if (payload.preferFridge) {
    const best = Math.max(...candidates.map((item) => item.matchedCount))
    candidates = candidates.filter((item) => item.matchedCount === best)
  }
  return { recommendation: clone(candidates[Math.floor(Math.random() * candidates.length)]) }
}

function mockRecipeType(recipe) {
  const category = mockState.categories.find((item) => item.id === recipe.categoryId)?.name || ''
  const text = `${recipe.title} ${category}`
  if (/汤|羹|煲/.test(text)) return '汤羹'
  if (/烘焙|甜|蛋糕|布丁/.test(text)) return '甜点'
  if (/减脂|轻食|西兰花|青菜|土豆|豆腐/.test(text)) return '素菜'
  return '主菜'
}

function mockTasteScore(item, tags) {
  if (!tags.length) return 0
  const category = mockState.categories.find((value) => value.id === item.recipe.categoryId)?.name || ''
  const text = `${item.recipe.title} ${item.recipe.notes || ''} ${category} ${item.ingredients.map((value) => value.name).join(' ')}`
  const rules = { 清淡鲜美: /清蒸|豆腐|青菜|西兰花|鲜/, 家常下饭: /家常|红烧|炒|下饭/, 香辣过瘾: /辣|麻婆|豆瓣|花椒/, 减脂轻食: /减脂|鸡胸|沙拉|轻食/, 暖胃汤羹: /汤|羹|煲/ }
  return tags.reduce((score, tag) => score + ((tag === '快手省时' && Number(item.recipe.cookTime || 30) <= 20) || rules[tag]?.test(text) ? 2 : 0), 0)
}

function mergeMockIngredients(dishes, missingOnly) {
  const values = new Map()
  dishes.forEach((dish) => (missingOnly ? dish.missingIngredients : dish.ingredients).forEach((ingredient) => {
    const key = normalizeFridgeName(ingredient.name)
    const item = values.get(key) || { name: ingredient.name, amounts: [] }
    if (ingredient.amount && !item.amounts.includes(ingredient.amount)) item.amounts.push(ingredient.amount)
    values.set(key, item)
  }))
  return [...values.values()].map((item) => ({ name: item.name, amount: item.amounts.join('、'), amounts: item.amounts }))
}

function mockBanquetMenu(payload) {
  const target = Number(payload.guestCount) <= 2 ? 3 : Number(payload.guestCount) <= 4 ? 5 : Number(payload.guestCount) <= 6 ? 7 : 9
  const tags = Array.isArray(payload.tasteTags) ? payload.tasteTags : []
  const candidates = mockFridgeRecommendations(payload.planId).sort((left, right) => mockTasteScore(right, tags) - mockTasteScore(left, tags) || (payload.preferFridge ? right.matchedCount - left.matchedCount : 0) || Number(left.recipe.cookTime || 30) - Number(right.recipe.cookTime || 30))
  if (!candidates.length) throw new Error('当前方案还没有菜谱，先添加菜谱再生成菜单')
  const dishes = []
  ;['主菜', '素菜', '汤羹', '甜点'].forEach((type) => {
    const candidate = candidates.find((item) => item.menuType === type && !dishes.some((dish) => dish.recipe.id === item.recipe.id))
    if (candidate && dishes.length < target) dishes.push(candidate)
  })
  candidates.forEach((item) => { if (dishes.length < target && !dishes.some((dish) => dish.recipe.id === item.recipe.id)) dishes.push(item) })
  return clone({ guestCount: Number(payload.guestCount), recommendedDishCount: target, dishes, candidates, totalCookTime: dishes.reduce((total, item) => total + Number(item.recipe.cookTime || 30), 0), ingredients: mergeMockIngredients(dishes, false), missingIngredients: mergeMockIngredients(dishes, true) })
}

function normalizeSteps(items) {
  if (!Array.isArray(items) || items.length === 0) throw new Error('至少保留一个步骤')
  return items.map((item) => {
    const description = requiredText(item?.description, '步骤描述', 1000)
    const rawTimer = item?.timerSeconds
    const timerSeconds = rawTimer === null || rawTimer === undefined || rawTimer === '' ? 0 : Number(rawTimer)
    if (!Number.isInteger(timerSeconds) || timerSeconds < 0 || timerSeconds > 86400) throw new Error('步骤计时需在1秒至24小时之间')
    return { description, stepImage: normalizeImage(item?.stepImage), timerSeconds }
  })
}

function saveMockRecipe(payload) {
  const plan = getMockPlan(payload.planId)
  const title = requiredText(payload.title, '菜谱名称', 60)
  const selectedCategory = Number(payload.categoryId || 0)
  const category = selectedCategory > 0
    ? getMockCategory(selectedCategory)
    : mockState.categories.find((item) => item.planId === plan.id && item.system)
  if (!category || category.planId !== plan.id) throw new Error('分类不属于当前方案')
  const ingredients = normalizeIngredients(payload.ingredients)
  const steps = normalizeSteps(payload.steps)
  const now = Date.now()
  const recipeId = Number(payload.id || 0)
  const recipe = recipeId ? getMockRecipe(recipeId) : { id: nextId(), planId: plan.id, cookCount: 0, lastCookedAt: null }
  if (recipeId && mockState.cookingSession?.recipeId === recipeId) throw new Error('正在制作的菜谱不可编辑或删除')
  if (recipe.planId !== plan.id) throw new Error('不能将菜谱移动到其他方案')
  recipe.categoryId = category.id
  recipe.title = title
  recipe.coverImage = normalizeImage(payload.coverImage)
  recipe.cookTime = normalizeCookTime(payload.cookTime)
  recipe.difficulty = normalizeDifficulty(payload.difficulty)
  recipe.notes = String(payload.notes || '').trim()
  recipe.updatedAt = now
  if (!recipeId) mockState.recipes.push(recipe)
  mockState.ingredients = mockState.ingredients.filter((item) => item.recipeId !== recipe.id)
  mockState.steps = mockState.steps.filter((item) => item.recipeId !== recipe.id)
  ingredients.forEach((item, index) => mockState.ingredients.push({ id: nextId(), recipeId: recipe.id, ...item, sortOrder: index }))
  steps.forEach((item, index) => mockState.steps.push({ id: nextId(), recipeId: recipe.id, ...item, stepNumber: index + 1 }))
  return recipeDetail(recipe.id)
}

function pickMockImage() {
  return new Promise((resolve) => {
    const input = document.createElement('input')
    input.type = 'file'
    input.accept = 'image/*'
    input.style.display = 'none'
    const finish = (result) => {
      input.remove()
      resolve(result)
    }
    input.addEventListener('change', () => {
      const file = input.files?.[0]
      if (!file) {
        finish({ cancelled: true })
        return
      }
      const reader = new FileReader()
      reader.onload = () => finish({ fileName: reader.result, url: reader.result, cancelled: false })
      reader.onerror = () => finish({ cancelled: true })
      reader.readAsDataURL(file)
    })
    input.addEventListener('cancel', () => finish({ cancelled: true }), { once: true })
    document.body.appendChild(input)
    input.click()
  })
}

function pickMockImportFile() {
  return new Promise((resolve) => {
    const input = document.createElement('input')
    input.type = 'file'
    input.accept = '.myrecipe,application/zip,application/octet-stream'
    input.style.display = 'none'
    const finish = (result) => {
      input.remove()
      resolve(result)
    }
    input.addEventListener('change', () => {
      const file = input.files?.[0]
      if (!file) {
        finish({ cancelled: true })
        return
      }
      const name = file.name.toLowerCase()
      mockState.pendingImportPreview = createMockImportPreview(name.includes('backup') ? 'backup' : name.includes('plan') ? 'plan' : 'recipe')
      finish({ cancelled: false })
    })
    input.addEventListener('cancel', () => finish({ cancelled: true }), { once: true })
    document.body.appendChild(input)
    input.click()
  })
}

function createMockImportPreview(type = 'recipe') {
  mockBootstrap()
  const plan = mockState.plans.find((item) => item.id === mockState.selectedPlanId)
  const source = mockState.recipes.find((item) => item.planId === plan.id)
  const recipe = source
    ? clone(source)
    : { title: '导入示例菜谱', categoryId: mockState.categories.find((item) => item.planId === plan.id && item.system)?.id, cookTime: null, difficulty: 3, notes: '', coverImage: null }
  return {
    previewToken: `mock-import-${nextId()}`,
    type,
    formatVersion: 1,
    exportedAt: Date.now(),
    stats: {
      planCount: type === 'recipe' ? 0 : 1,
      categoryCount: type === 'recipe' ? 0 : mockState.categories.filter((item) => item.planId === plan.id).length,
      recipeCount: 1,
      imageCount: 0
    },
    recipeTitles: [recipe.title],
    mockRecipe: recipe,
    mockPlanName: plan.name
  }
}

function mockQrDataUrl(title) {
  const safeTitle = String(title || '蓝味食笺').replace(/[&<>"']/g, (character) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[character]))
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="720" height="720" viewBox="0 0 720 720"><rect width="720" height="720" fill="#fff"/><rect x="46" y="46" width="628" height="628" fill="none" stroke="#2c3338" stroke-width="18"/><text x="360" y="335" text-anchor="middle" font-size="42" fill="#2c3338">蓝味食笺</text><text x="360" y="392" text-anchor="middle" font-size="24" fill="#6b8e9b">浏览器调试二维码</text><text x="360" y="446" text-anchor="middle" font-size="22" fill="#2c3338">${safeTitle}</text></svg>`
  return `data:image/svg+xml;base64,${btoa(unescape(encodeURIComponent(svg)))}`
}

function createMockQrPreview() {
  mockBootstrap()
  mockState.pendingImportPreview = createMockImportPreview('recipe')
  return clone(mockState.pendingImportPreview)
}

function importMockPreview(payload) {
  const preview = mockState.pendingImportPreview
  if (!preview || preview.previewToken !== payload.previewToken) throw new Error('导入预览已失效，请重新选择文件')
  if (mockState.cookingSession) throw new Error('正在制作菜谱中，请先结束制作后再导入')
  const source = preview.mockRecipe
  const customTitle = String(payload.customTitle || '').trim()
  if (preview.type === 'recipe' && customTitle.length > 60) throw new Error('菜谱名称不能超过60字')
  const ingredients = source.id ? mockState.ingredients.filter((item) => item.recipeId === source.id) : []
  const steps = source.id ? mockState.steps.filter((item) => item.recipeId === source.id) : [{ description: '按喜好完成烹饪', stepImage: null, timerSeconds: 0 }]
  const payloadRecipe = (planId) => ({
    id: 0,
    planId,
    categoryId: 0,
    title: preview.type === 'recipe' && customTitle ? customTitle : source.title,
    coverImage: null,
    cookTime: source.cookTime,
    difficulty: source.difficulty || 3,
    notes: source.notes || '',
    ingredients: ingredients.map((item) => ({ name: item.name, amount: item.amount })),
    steps: steps.map((item) => ({ description: item.description, stepImage: null, timerSeconds: item.timerSeconds || 0 }))
  })
  let planId = Number(payload.targetPlanId || 0)
  if (preview.type === 'recipe') {
    getMockPlan(planId)
  } else {
    let planName = preview.mockPlanName || '导入方案'
    if (mockState.plans.some((item) => item.name === planName)) planName = `${planName}（导入）`
    let index = 2
    while (mockState.plans.some((item) => item.name === planName)) planName = `${preview.mockPlanName || '导入方案'}（导入${index++}）`
    const now = Date.now()
    const plan = { id: nextId(), name: planName, lastOpenedAt: now, createdAt: now, updatedAt: now }
    mockState.plans.push(plan)
    createDefaultCategories(plan.id)
    planId = plan.id
    mockState.selectedPlanId = planId
  }
  const detail = saveMockRecipe(payloadRecipe(planId))
  mockState.pendingImportPreview = null
  return { planId, recipeId: detail.recipe.id, importedPlanCount: preview.type === 'recipe' ? 0 : 1, importedRecipeCount: 1 }
}

function callMock(method, payload) {
  const now = Date.now()
  if (method === 'getBootstrapState') return mockBootstrap()
  if (method === 'getLicenseState') return mockLicenseState()
  if (method === 'activateLicense') {
    const code = String(payload.code || '').replace(/[\s-]/g, '').toUpperCase()
    if (code !== 'BF1PERMANENT') throw new Error('浏览器调试模式仅支持模拟码 BF1-PERMANENT')
    mockState.license.permanent = true
    return { message: '永久激活成功', state: mockLicenseState() }
  }
  if (method === 'createPlan') {
    const name = requiredText(payload.name, '方案名称')
    if (mockState.plans.some((item) => item.name === name)) throw new Error('方案名称已存在')
    const plan = { id: nextId(), name, lastOpenedAt: now, createdAt: now, updatedAt: now }
    mockState.plans.push(plan)
    createDefaultCategories(plan.id)
    return clone(plan)
  }
  if (method === 'selectPlan') {
    const plan = getMockPlan(payload.planId)
    plan.lastOpenedAt = now
    plan.updatedAt = now
    mockState.selectedPlanId = plan.id
    return mockBootstrap()
  }
  if (method === 'renamePlan') {
    const plan = getMockPlan(payload.planId)
    const name = requiredText(payload.name, '方案名称')
    if (mockState.plans.some((item) => item.id !== plan.id && item.name === name)) throw new Error('方案名称已存在')
    plan.name = name
    plan.updatedAt = now
    return mockBootstrap()
  }
  if (method === 'deletePlan') {
    if (mockState.plans.length <= 1) throw new Error('至少保留一个方案')
    const plan = getMockPlan(payload.planId)
    if (mockState.cookingSession && mockState.cookingSession.recipeId
      && getMockRecipe(mockState.cookingSession.recipeId).planId === plan.id) {
      throw new Error('当前方案有菜谱正在制作中，请先结束制作')
    }
    const recipeIds = mockState.recipes.filter((item) => item.planId === plan.id).map((item) => item.id)
    mockState.plans = mockState.plans.filter((item) => item.id !== plan.id)
    mockState.categories = mockState.categories.filter((item) => item.planId !== plan.id)
    mockState.recipes = mockState.recipes.filter((item) => item.planId !== plan.id)
    mockState.ingredients = mockState.ingredients.filter((item) => !recipeIds.includes(item.recipeId))
    mockState.steps = mockState.steps.filter((item) => !recipeIds.includes(item.recipeId))
    mockState.cookingLogs = mockState.cookingLogs.filter((item) => !recipeIds.includes(item.recipeId))
    mockState.fridgeItems = mockState.fridgeItems.filter((item) => item.planId !== plan.id)
    if (mockState.selectedPlanId === plan.id) mockState.selectedPlanId = mockState.plans[0].id
    return mockBootstrap()
  }
  if (method === 'clearPlan') {
    const plan = getMockPlan(payload.planId)
    if (mockState.cookingSession && mockState.cookingSession.recipeId
      && getMockRecipe(mockState.cookingSession.recipeId).planId === plan.id) {
      throw new Error('当前方案有菜谱正在制作中，请先结束制作')
    }
    const recipeIds = mockState.recipes.filter((item) => item.planId === plan.id).map((item) => item.id)
    mockState.recipes = mockState.recipes.filter((item) => item.planId !== plan.id)
    mockState.ingredients = mockState.ingredients.filter((item) => !recipeIds.includes(item.recipeId))
    mockState.steps = mockState.steps.filter((item) => !recipeIds.includes(item.recipeId))
    mockState.cookingLogs = mockState.cookingLogs.filter((item) => !recipeIds.includes(item.recipeId))
    return mockBootstrap()
  }
  if (method === 'createCategory') {
    const plan = getMockPlan(payload.planId)
    const name = requiredText(payload.name, '分类名称')
    if (mockState.categories.some((item) => item.planId === plan.id && item.name === name)) throw new Error('分类名称已存在')
    const category = { id: nextId(), planId: plan.id, name, system: false, sortOrder: mockState.categories.filter((item) => item.planId === plan.id).length }
    mockState.categories.push(category)
    return clone(category)
  }
  if (method === 'renameCategory') {
    const category = getMockCategory(payload.categoryId)
    if (category.system) throw new Error('未分类不可重命名')
    const name = requiredText(payload.name, '分类名称')
    if (mockState.categories.some((item) => item.planId === category.planId && item.id !== category.id && item.name === name)) throw new Error('分类名称已存在')
    category.name = name
    return mockBootstrap()
  }
  if (method === 'deleteCategory') {
    const category = getMockCategory(payload.categoryId)
    if (category.system) throw new Error('未分类不可删除')
    const fallback = mockState.categories.find((item) => item.planId === category.planId && item.system)
    mockState.recipes.forEach((recipe) => {
      if (recipe.categoryId === category.id) recipe.categoryId = fallback.id
    })
    mockState.categories = mockState.categories.filter((item) => item.id !== category.id)
    return mockBootstrap()
  }
  if (method === 'getPlanRecipeCount') {
    getMockPlan(payload.planId)
    return mockState.recipes.filter((recipe) => recipe.planId === Number(payload.planId)).length
  }
  if (method === 'getPlanImpact') {
    const plan = getMockPlan(payload.planId)
    const recipeIds = mockState.recipes.filter((recipe) => recipe.planId === plan.id).map((recipe) => recipe.id)
    const imageNames = new Set()
    mockState.recipes.filter((recipe) => recipe.planId === plan.id && recipe.coverImage).forEach((recipe) => imageNames.add(recipe.coverImage))
    mockState.steps.filter((step) => recipeIds.includes(step.recipeId) && step.stepImage).forEach((step) => imageNames.add(step.stepImage))
    return {
      categoryCount: mockState.categories.filter((category) => category.planId === plan.id).length,
      recipeCount: recipeIds.length,
      imageCount: imageNames.size
    }
  }
  if (method === 'getCategoryRecipeCount') {
    getMockCategory(payload.categoryId)
    return mockState.recipes.filter((recipe) => recipe.categoryId === Number(payload.categoryId)).length
  }
  if (method === 'listFridgeItems') {
    getMockPlan(payload.planId)
    return clone(mockState.fridgeItems.filter((item) => item.planId === Number(payload.planId)).sort((left, right) => right.updatedAt - left.updatedAt))
  }
  if (method === 'saveFridgeItem') {
    const plan = getMockPlan(payload.planId)
    const name = normalizeFridgeName(payload.name)
    const amount = String(payload.amount || '').trim()
    if (amount.length > 60) throw new Error('数量或备注不能超过60字')
    const storageType = ['fridge', 'freezer', 'pantry'].includes(payload.storageType) ? payload.storageType : 'fridge'
    const existing = mockState.fridgeItems.find((item) => item.planId === plan.id && item.name === name)
    const id = Number(payload.id || 0)
    const item = id ? mockState.fridgeItems.find((value) => value.id === id && value.planId === plan.id) : null
    if (id && !item) throw new Error('库存食材不存在')
    if (existing && existing !== item) {
      existing.amount = amount
      existing.storageType = storageType
      existing.updatedAt = now
      if (item) mockState.fridgeItems = mockState.fridgeItems.filter((value) => value.id !== item.id)
      return clone(existing)
    }
    const target = item || { id: nextId(), planId: plan.id }
    target.name = name
    target.amount = amount
    target.storageType = storageType
    target.updatedAt = now
    if (!item) mockState.fridgeItems.push(target)
    return clone(target)
  }
  if (method === 'deleteFridgeItem') {
    const index = mockState.fridgeItems.findIndex((item) => item.id === Number(payload.id))
    if (index < 0) throw new Error('库存食材不存在')
    mockState.fridgeItems.splice(index, 1)
    return true
  }
  if (method === 'deleteFridgeItems') {
    if (!Array.isArray(payload.ids) || !payload.ids.length) throw new Error('请选择要删除的食材')
    const ids = new Set(payload.ids.map(Number))
    mockState.fridgeItems = mockState.fridgeItems.filter((item) => !ids.has(item.id))
    return true
  }
  if (method === 'getFridgeRecommendations') return clone(mockFridgeRecommendations(payload.planId))
  if (method === 'drawBlindBox') return mockBlindBox(payload)
  if (method === 'generateBanquetMenu') return mockBanquetMenu(payload)
  if (method === 'getRecipeDetail') return recipeDetail(payload.recipeId)
  if (method === 'saveRecipe') return saveMockRecipe(payload)
  if (method === 'deleteRecipe') {
    const recipe = getMockRecipe(payload.recipeId)
    if (mockState.cookingSession?.recipeId === recipe.id) throw new Error('正在制作的菜谱不可编辑或删除')
    mockState.recipes = mockState.recipes.filter((item) => item.id !== recipe.id)
    mockState.ingredients = mockState.ingredients.filter((item) => item.recipeId !== recipe.id)
    mockState.steps = mockState.steps.filter((item) => item.recipeId !== recipe.id)
    mockState.cookingLogs = mockState.cookingLogs.filter((item) => item.recipeId !== recipe.id)
    return mockBootstrap()
  }
  if (method === 'searchRecipes') {
    const planId = Number(payload.planId)
    const categoryId = Number(payload.categoryId || 0)
    const keyword = String(payload.keyword || '').trim().toLowerCase()
    return clone(mockState.recipes.filter((recipe) => {
      if (recipe.planId !== planId || (categoryId > 0 && recipe.categoryId !== categoryId)) return false
      if (!keyword) return true
      const titleMatches = recipe.title.toLowerCase().includes(keyword)
      const ingredientMatches = mockState.ingredients.some((item) => item.recipeId === recipe.id && item.name.toLowerCase().includes(keyword))
      return titleMatches || ingredientMatches
    }).sort((left, right) => right.updatedAt - left.updatedAt))
  }
  if (method === 'pickAndCompressImage') return pickMockImage()
  if (method === 'exportRecipe' || method === 'exportPlan' || method === 'exportAllBackup') {
    return { fileName: `blue-flavor-${Date.now()}.myrecipe`, stats: { planCount: 1, categoryCount: 0, recipeCount: 1, imageCount: 0 } }
  }
  if (method === 'generateRecipeQrCode') {
    const detail = recipeDetail(payload.recipeId)
    const qrText = JSON.stringify({
      v: 1,
      t: detail.recipe.title,
      c: mockState.categories.find((item) => item.id === detail.recipe.categoryId)?.name || '未分类',
      u: detail.recipe.cookTime,
      d: detail.recipe.difficulty,
      n: detail.recipe.notes,
      i: detail.ingredients.map((item) => [item.name, item.amount]),
      s: detail.steps.map((item) => [item.description, item.timerSeconds])
    })
    if (new TextEncoder().encode(qrText).length > 1800) throw new Error('当前菜谱文字内容较多，超出单张二维码容量，请使用 .myrecipe 文件分享')
    return { title: detail.recipe.title, dataUrl: mockQrDataUrl(detail.recipe.title) }
  }
  if (method === 'scanRecipeQrCode') return createMockQrPreview()
  if (method === 'pickImportFile') return pickMockImportFile()
  if (method === 'prepareImportFromPendingUri') {
    if (!mockState.pendingImportPreview) mockState.pendingImportPreview = createMockImportPreview()
    return clone(mockState.pendingImportPreview)
  }
  if (method === 'commitImport') return importMockPreview(payload)
  if (method === 'discardImportPreview') {
    mockState.pendingImportPreview = null
    return true
  }
  if (method === 'getCookingState') return mockCookingState()
  if (method === 'startCooking') {
    const recipe = getMockRecipe(payload.recipeId)
    if (mockState.cookingSession && mockState.cookingSession.recipeId !== recipe.id) {
      if (!payload.replaceExisting) throw new Error(`当前正在制作《${getMockRecipe(mockState.cookingSession.recipeId).title}》，请确认切换`)
      mockState.activeTimers = mockState.activeTimers.filter((item) => Number(item.recipeId) <= 0)
    }
    if (!mockState.cookingSession || mockState.cookingSession.recipeId !== recipe.id) {
      mockState.cookingSession = {
        id: 1,
        recipeId: recipe.id,
        checkedIngredientIdsJson: [],
        completedStepIdsJson: [],
        startedAt: now,
        status: 'active'
      }
    }
    return mockCookingState()
  }
  if (method === 'updateCookingProgress') {
    const session = requireMockCookingSession()
    session.checkedIngredientIdsJson = Array.isArray(payload.checkedIngredientIds) ? payload.checkedIngredientIds.map(Number) : []
    session.completedStepIdsJson = Array.isArray(payload.completedStepIds) ? payload.completedStepIds.map(Number) : []
    return mockCookingState()
  }
  if (method === 'finishCooking') {
    const session = requireMockCookingSession()
    if (payload.recordCount !== false) recordMockCook(session.recipeId, payload.reviewNote)
    mockState.cookingSession = null
    mockState.activeTimers = mockState.activeTimers.filter((item) => Number(item.recipeId) <= 0)
    return mockCookingState()
  }
  if (method === 'recordManualCook') {
    recordMockCook(payload.recipeId, payload.reviewNote)
    return recipeDetail(payload.recipeId)
  }
  if (method === 'getRecipeCookingLogs') {
    getMockRecipe(payload.recipeId)
    return clone(mockState.cookingLogs
      .filter((log) => log.recipeId === Number(payload.recipeId))
      .sort((left, right) => right.cookedAt - left.cookedAt || right.id - left.id))
  }
  if (method === 'getCookingStats') return mockCookingStats(payload.planId)
  if (method === 'startTimer') {
    const session = requireMockCookingSession()
    const durationSeconds = Number(payload.durationSeconds)
    if (session.recipeId !== Number(payload.recipeId)) throw new Error('计时菜谱无效')
    if (!Number.isInteger(durationSeconds) || durationSeconds < 1 || durationSeconds > 86400) throw new Error('计时需在1秒至24小时之间')
    const stepId = payload.stepId ? Number(payload.stepId) : null
    const slotId = allocateMockTimerSlot(session.recipeId, stepId)
    const timer = {
      id: slotId,
      recipeId: session.recipeId,
      stepId,
      label: String(payload.label || '倒计时').trim() || '倒计时',
      durationSeconds,
      endsAt: now + durationSeconds * 1000,
      remainingWhenPaused: 0,
      status: 'running'
    }
    mockState.activeTimers = mockState.activeTimers.filter((item) => item.id !== slotId)
    mockState.activeTimers.push(timer)
    return mockCookingState()
  }
  if (method === 'startStandaloneTimer') {
    const durationSeconds = Number(payload.durationSeconds)
    if (!Number.isInteger(durationSeconds) || durationSeconds < 1 || durationSeconds > 86400) throw new Error('计时需在1秒至24小时之间')
    const slotId = allocateMockTimerSlot(0, null)
    const timer = {
      id: slotId,
      recipeId: 0,
      stepId: null,
      label: String(payload.label || '做菜倒计时').trim() || '做菜倒计时',
      durationSeconds,
      endsAt: now + durationSeconds * 1000,
      remainingWhenPaused: 0,
      status: 'running'
    }
    mockState.activeTimers.push(timer)
    return mockCookingState()
  }
  if (method === 'pauseTimer') {
    const timer = findMockTargetTimer(payload.timerId)
    if (!timer || timer.status === 'completed') throw new Error('当前没有可操作的倒计时')
    if (timer.status === 'running') {
      timer.remainingWhenPaused = Math.max(0, timer.endsAt - now)
      timer.endsAt = 0
      timer.status = 'paused'
    }
    return mockCookingState()
  }
  if (method === 'resumeTimer') {
    const timer = findMockTargetTimer(payload.timerId)
    if (!timer || timer.status === 'completed') throw new Error('当前没有可操作的倒计时')
    if (timer.status === 'paused') {
      if (timer.remainingWhenPaused < 1) throw new Error('倒计时已结束')
      timer.endsAt = now + timer.remainingWhenPaused
      timer.remainingWhenPaused = 0
      timer.status = 'running'
    }
    return mockCookingState()
  }
  if (method === 'cancelTimer') {
    const timerId = Number(payload.timerId || 0)
    if (timerId > 0) {
      mockState.activeTimers = mockState.activeTimers.filter((item) => item.id !== timerId)
    } else {
      mockState.activeTimers = []
    }
    return mockCookingState()
  }
  if (method === 'speakText') {
    const text = String(payload.text || '').trim()
    const rate = Math.max(0.6, Math.min(1.6, Number(payload.rate || 1.0) || 1.0))
    if (text && typeof window !== 'undefined' && 'speechSynthesis' in window && typeof SpeechSynthesisUtterance !== 'undefined') {
      try {
        window.speechSynthesis.cancel()
        const utterance = new SpeechSynthesisUtterance(text)
        utterance.lang = 'zh-CN'
        utterance.rate = rate
        window.speechSynthesis.speak(utterance)
      } catch {
        // 浏览器禁用或无语音引擎时静默忽略。
      }
    }
    return { supported: typeof window !== 'undefined' && 'speechSynthesis' in window }
  }
  if (method === 'stopSpeech') {
    if (typeof window !== 'undefined' && 'speechSynthesis' in window) {
      try {
        window.speechSynthesis.cancel()
      } catch {
        // 忽略停止异常。
      }
    }
    return true
  }
  if (method === 'setVolumeKeyNavEnabled') return Boolean(payload.enabled)
  if (method === 'setKeepScreenOn') return true
  if (method === 'requestTimerPermissions') return { notificationGranted: true, exactAlarmGranted: true }
  throw new Error(`暂不支持 ${method}`)
}

window.AndroidBridgeClient = {
  resolve(callbackId, payload) {
    const deferred = pendingCalls.get(callbackId)
    if (!deferred) return
    pendingCalls.delete(callbackId)
    if (payload.success) deferred.resolve(payload.data)
    else deferred.reject(new Error(payload.data || '操作失败'))
  }
}

export function callNative(method, payload = {}) {
  if (!window.AndroidBridge || typeof window.AndroidBridge[method] !== 'function') {
    return Promise.resolve().then(() => callMock(method, payload))
  }
  const callbackId = `${Date.now()}-${++sequence}`
  return new Promise((resolve, reject) => {
    pendingCalls.set(callbackId, { resolve, reject })
    try {
      window.AndroidBridge[method](JSON.stringify(payload), callbackId)
    } catch (error) {
      pendingCalls.delete(callbackId)
      reject(error)
    }
  })
}
