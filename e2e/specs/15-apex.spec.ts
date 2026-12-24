import { expect, test } from '../fixtures.ts'

// DOM-2 (D-1545, D-1546, D-1547): since the move to zettelkast.com the old hosts only redirect. app.finance-nl.com,
// finance-nl.com and www.finance-nl.com send every path, with its query, to https://finance.zettelkast.com;
// auth.finance-nl.com sends it to https://auth.zettelkast.com. The answer is 307 until the January import and 308
// after it (D-1546); both are accepted, so that change needs no edit here. Production only, and only once the owner
// says the old hosts redirect (E2E_APEX_LIVE=1); until then the spec skips. It signs in nowhere and touches no account.

const APP = 'https://finance.zettelkast.com'
const AUTH = 'https://auth.zettelkast.com'

const APP_PATHS = ['/', '/entries?page=2&x=a%20b', '/api/me', '/oauth2/authorization/keycloak', '/privacy', '/logout']
const AUTH_PATHS = ['/realms/myapps/.well-known/openid-configuration',
  '/realms/myapps/account/?referrer=finance-tracker', '/realms/myapps/protocol/openid-connect/auth?client_id=x&state=y']

test.beforeEach(({ target }) => {
  test.skip(target.name !== 'prod', 'The old hosts are production’s only.')
  test.skip(process.env.E2E_APEX_LIVE !== '1', 'The old hosts don’t redirect yet (set E2E_APEX_LIVE=1 once they do).')
})

for (const [host, to, paths] of [
  ['app.finance-nl.com', APP, APP_PATHS],
  ['finance-nl.com', APP, APP_PATHS],
  ['www.finance-nl.com', APP, APP_PATHS],
  ['auth.finance-nl.com', AUTH, AUTH_PATHS],
] as const) {
  test(`${host} redirects to ${new URL(to).host}, keeping path and query`, async ({ anonymous }) => {
    const { context } = await anonymous()
    for (const path of paths) {
      const response = await context.request.get(`https://${host}${path}`, { maxRedirects: 0 })
      expect([307, 308].includes(response.status()), `${host}${path} answered ${response.status()}`).toBe(true)
      expect(response.headers().location, `${host}${path}`).toBe(`${to}${path}`)
    }
  })
}
