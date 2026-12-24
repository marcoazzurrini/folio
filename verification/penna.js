// Read-only Penna CLI snippet. Capture the full boards and the clip handoff.
let frames = 0
for (const p of State().pages) {
  const ids = FindIds(n => n.x !== undefined, p.id, 1000)
  for (const id of ids) Check(id)
  frames += ids.length
}
Print('frames=' + frames)
for (const orientation of ['Landscape', 'Portrait']) {
  const p = State().pages.find(p => p.name.endsWith('Screens · ' + orientation))
  const devices = FindIds(n => n.x !== undefined &&
    (orientation === 'Landscape' ? n.style.width === 1480 && n.style.height === 924 :
      n.style.width === 924 && n.style.height === 1480), p.id, 1000)
  if (devices.length < 24) throw Error('Missing designs in ' + orientation)
  Screenshot(p.id, {scale: .14})
  const clip = orientation + ' · Select a figure'
  const stage = name => FindIds(n => n.name === 'Preview • ' + name, clip)[0]
  const drag = stage('Drag to canvas'), drop = stage('Keep the source')
  if (!drag || !drop) throw Error('Missing clip sequence')
  Filmstrip(clip, {from:{[drag]:'shown',[drop]:'hidden'},state:{[drag]:'hidden',[drop]:'shown'},
    times:[0,80,280],scale:.3})
}
