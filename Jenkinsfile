@Library('wf-ci') _

wfBuild(
    repo: 'CombinedAssault',
    upstream: ['WfLib/main', 'Advanced-Hitbox-Framework/main', 'GemRender/main'],
    await: ['WfLib/main', 'Advanced-Hitbox-Framework/main', 'GemRender/main'],
    jdk: '21',
    zig: true,
    branches: ['main'],
    build: 'build --no-daemon --stacktrace',
    publish: 'publish --no-daemon --stacktrace',
)
