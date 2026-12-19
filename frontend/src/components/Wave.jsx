// A family of curves echoes the sweep underneath the supplied wordmark.
const lines = Array.from({ length: 65 }, (_, i) => {
  const t = i / 64
  return ['M', -5, 290 + 145 * t, 'C', 290, 440 - 490 * t,
    470, -150 + 790 * t, 1005, 55 + 325 * t].join(' ')
})

export default function Wave() {
  return (
    <svg className="wave" viewBox="0 0 1000 520" fill="none" stroke="currentColor"
      preserveAspectRatio="none" aria-hidden="true" focusable="false">
      {lines.map((d, i) => <path key={d} d={d} opacity={0.83 - i / 105} />)}
    </svg>
  )
}
