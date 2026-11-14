const pendingCalls = new Map()
let sequence = 0

const mockState = {
  plans: [],
  categories: [],
  recipes: [],
  selectedPlanId: 0
}

function nextId() {
  sequence += 1
  return Date.now() + sequence
}

function clone(value) {
  return JSON.parse(JSON.stringify(value))
}

function mockBootstrap() {
  if (mockState.plans.length === 0) {
    const now = Date.now()
    const plan = { id: nextId(), name: '方案一', lastOpenedAt: now, createdAt: now, updatedAt: now }
    mockState.plans.push(plan)
    mockState.selectedPlanId = plan.id
    ;['未分类', '家常小炒', '汤羹煲仔', '烘焙甜点', '减脂轻食'].forEach((name, index) => {
      mockState.categories.push({ id: nextId(), planId: plan.id, name, system: index === 0, sortOrder: index })
    })
  }
  const selectedPlanId = mockState.selectedPlanId
  return {
    plans: mockState.plans.slice().sort((left, right) => right.lastOpenedAt - left.lastOpenedAt),
    selectedPlanId,
    categories: mockState.categories.filter((item) => item.planId === selectedPlanId),
    recipes: mockState.recipes.filter((item) => item.planId === selectedPlanId)
  }
}

function getMockPlan(planId) {
  const plan = mockState.plans.find((item) => item.id === planId)
  if (!plan) throw new Error('方案不存在')
  return plan
}

function requiredText(value, fieldName) {
  const normalized = String(value || '').trim()
  if (!normalized) throw new Error(`${fieldName}不能为空`)
  if (normalized.length > 30) throw new Error(`${fieldName}不能超过30字`)
  return normalized
}

function callMock(method, payload) {
  const now = Date.now()
  if (method === 'getBootstrapState') return mockBootstrap()
  if (method === 'createPlan') {
    const name = requiredText(payload.name, '方案名称')
    if (mockState.plans.some((item) => item.name === name)) throw new Error('方案名称已存在')
    const plan = { id: nextId(), name, lastOpenedAt: now, createdAt: now, updatedAt: now }
    mockState.plans.push(plan)
    ;['未分类', '家常小炒', '汤羹煲仔', '烘焙甜点', '减脂轻食'].forEach((categoryName, index) => {
      mockState.categories.push({ id: nextId(), planId: plan.id, name: categoryName, system: index === 0, sortOrder: index })
    })
    return plan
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
    mockState.plans = mockState.plans.filter((item) => item.id !== payload.planId)
    mockState.categories = mockState.categories.filter((item) => item.planId !== payload.planId)
    mockState.recipes = mockState.recipes.filter((item) => item.planId !== payload.planId)
    if (mockState.selectedPlanId === payload.planId) mockState.selectedPlanId = mockState.plans[0].id
    return mockBootstrap()
  }
  if (method === 'clearPlan') {
    getMockPlan(payload.planId)
    mockState.recipes = mockState.recipes.filter((item) => item.planId !== payload.planId)
    return mockBootstrap()
  }
  if (method === 'createCategory') {
    const plan = getMockPlan(payload.planId)
    const name = requiredText(payload.name, '分类名称')
    if (mockState.categories.some((item) => item.planId === plan.id && item.name === name)) throw new Error('分类名称已存在')
    const category = { id: nextId(), planId: plan.id, name, system: false, sortOrder: mockState.categories.filter((item) => item.planId === plan.id).length }
    mockState.categories.push(category)
    return category
  }
  if (method === 'renameCategory') {
    const category = mockState.categories.find((item) => item.id === payload.categoryId)
    if (!category) throw new Error('分类不存在')
    if (category.system) throw new Error('未分类不可重命名')
    const name = requiredText(payload.name, '分类名称')
    if (mockState.categories.some((item) => item.planId === category.planId && item.id !== category.id && item.name === name)) throw new Error('分类名称已存在')
    category.name = name
    return mockBootstrap()
  }
  if (method === 'deleteCategory') {
    const category = mockState.categories.find((item) => item.id === payload.categoryId)
    if (!category) throw new Error('分类不存在')
    if (category.system) throw new Error('未分类不可删除')
    const fallback = mockState.categories.find((item) => item.planId === category.planId && item.system)
    mockState.recipes.forEach((recipe) => {
      if (recipe.categoryId === category.id) recipe.categoryId = fallback.id
    })
    mockState.categories = mockState.categories.filter((item) => item.id !== category.id)
    return mockBootstrap()
  }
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