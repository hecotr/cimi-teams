import { randomBytes, randomUUID, scrypt, timingSafeEqual } from 'node:crypto'
import { mkdir, readFile, writeFile, rename } from 'node:fs/promises'
import { promisify } from 'node:util'
import pg from 'pg'

const { STATE, MODE, PGPORT, TEAMS_DB_PASSWORD } = process.env
if (!STATE || !PGPORT || !TEAMS_DB_PASSWORD) throw Error('Use the Teams launcher')
const pool = new pg.Pool({
  host: '127.0.0.1',
  database: 'teams',
  user: 'teams',
  port: Number(PGPORT),
  password: TEAMS_DB_PASSWORD,
  max: 5,
  connectionTimeoutMillis: 3000,
  statement_timeout: 5000,
  allowExitOnIdle: true,
})
const derive = promisify(scrypt)
const random = () => randomBytes(24).toString('base64url')
const id = () => randomUUID().replaceAll('-', '')
const hash = (value, salt) => derive(value, salt, 64, { N: 131072, r: 8, p: 1, maxmem: 192 * 1024 ** 2 })
const valid = (user) => typeof user === 'string' && /^[a-z][a-z0-9_.-]{1,31}$/.test(user)
const recordPath = (user) => STATE + '/accounts/' + user + '.json'

async function lookup(user) {
  if (!valid(user)) return null
  try {
    return JSON.parse(await readFile(recordPath(user), 'utf8'))
  } catch (error) {
    if (error.code === 'ENOENT') return null
    throw error
  }
}

export async function identity(session) {
  if (!session || session.until <= Date.now()) return
  const account = await lookup(session.user)
  if (!account || account.revision !== session.revision) return
  const {
    rows: [profile],
  } = await pool.query(
    `
    SELECT u.id AS sub, u.username AS preferred_username, u.display_name AS name,
      ARRAY(SELECT r.role_code FROM iam_user_role r WHERE r.user_id=u.id AND r.is_delete=0) AS roles
    FROM iam_user u WHERE u.id=$1 AND u.username=$2 AND u.is_delete=0 AND u.status='ACTIVE'
  `,
    [account.id, session.user],
  )
  return profile
}

export async function authenticate(user, password) {
  const account = await lookup(user)
  const actual = await hash(password, account?.salt || random())
  if (!account || !timingSafeEqual(actual, Buffer.from(account.hash, 'base64'))) return
  const session = { user, revision: account.revision, until: Date.now() + 8 * 3600000 }
  if (!(await identity(session))) return
  await pool.query('UPDATE iam_user SET last_login_at=now() WHERE id=$1', [account.id])
  return session
}

async function provision(user, name, mode) {
  if (!valid(user)) throw Error('Use 2–32 characters starting with a lowercase letter')
  const prior = await lookup(user)
  if (mode === 'bootstrap' && prior) return
  if (mode === 'add' && prior) throw Error('Account already exists')
  if (mode === 'rotate' && !prior) throw Error('Unknown account')
  const password = random(),
    salt = random(),
    userId = prior?.id || id()
  const record = { id: userId, salt, hash: (await hash(password, salt)).toString('base64'), revision: id() }
  const connection = await pool.connect()
  try {
    await connection.query('BEGIN')
    if (!prior) {
      await connection.query(
        `INSERT INTO iam_user(id,sso_subject,username,display_name,create_by,update_by)
        VALUES ($1,$2,$3,$4,'teams','teams')`,
        [userId, 'teams-' + userId, user, name || user],
      )
      for (const role of user === 'owner' && mode === 'bootstrap' ? ['USER', 'SUPER_ADMIN'] : ['USER']) {
        await connection.query(
          `INSERT INTO iam_user_role(id,user_id,role_code,granted_by,create_by,update_by)
          VALUES ($1,$2,$3,'teams','teams','teams')`,
          [id(), userId, role],
        )
      }
    }
    const file = STATE + '/initial/' + user + '.txt'
    await writeFile(file + '.new', password + '\n', { mode: 0o600 })
    await writeFile(recordPath(user) + '.new', JSON.stringify(record), { mode: 0o600 })
    await connection.query('COMMIT')
    await rename(file + '.new', file)
    await rename(recordPath(user) + '.new', recordPath(user))
    console.log('Account ' + user + ' provisioned. Private initial password file ' + file)
  } catch (error) {
    await connection.query('ROLLBACK')
    throw error
  } finally {
    connection.release()
  }
}
const [operation, user, display] = process.argv.slice(2)
if (['bootstrap', 'add', 'rotate'].includes(operation)) {
  await mkdir(STATE + '/accounts', { recursive: true, mode: 0o700 })
  await mkdir(STATE + '/initial', { recursive: true, mode: 0o700 })
  if (operation === 'bootstrap') {
    await provision('owner', '工作区管理员', operation)
    if (MODE === 'acceptance') {
      for (const [username, name] of Object.entries({
        dev: '研发成员',
        reviewer: '交付复核人',
        guest: '待邀请成员',
      }))
        await provision(username, name, operation)
    }
  } else await provision(user, display, operation)
  await pool.end()
}
