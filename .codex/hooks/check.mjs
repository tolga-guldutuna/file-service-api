import { spawnSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'

const root = fileURLToPath(new URL('../../', import.meta.url))

function git(...args) {
  return spawnSync('git', args, {
    cwd: root,
    encoding: 'utf8',
    timeout: 3000,
  })
}

function emit(output) {
  console.log(JSON.stringify(output))
}

if (process.argv[2] === 'start') {
  const changes = git('status', '--porcelain')
  const state = changes.status !== 0
    ? 'Git status unavailable.'
    : changes.stdout.trim()
      ? 'Working tree has local changes. Inspect and preserve existing work.'
      : 'Working tree is clean.'

  emit({
    hookSpecificOutput: {
      hookEventName: 'SessionStart',
      additionalContext: [
        state,
        'Read AGENTS.md and docs/ai/architecture.md for project constraints.',
        'Backend verification: mvn clean verify.',
        'Frontend verification from file-vault-frontend: npm ci, npm run lint, npm run build.',
        'Use isolated database and storage paths for runtime tests.',
      ].join('\n'),
    },
  })
} else if (process.argv[2] === 'stop') {
  const working = git('diff', '--check')
  const staged = git('diff', '--cached', '--check')
  const hasIssues = working.status !== 0 || staged.status !== 0
  emit(hasIssues ? {
    systemMessage: 'File Service API: Git diff check did not pass. Inspect git diff --check and git diff --cached --check before delivery.',
  } : {})
} else {
  process.exitCode = 1
}
