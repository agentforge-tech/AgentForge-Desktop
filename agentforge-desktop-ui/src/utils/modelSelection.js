// Platform models are shared by logged-in accounts; Agent bindings limit custom models.
export function selectableModels(models, modelIds = []) {
  if (!modelIds.length) return models
  return models.filter(model => model.source === 'PLATFORM' || modelIds.includes(model.id))
}
