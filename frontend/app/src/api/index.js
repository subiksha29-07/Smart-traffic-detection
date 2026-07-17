import axios from 'axios'

const token = () => localStorage.getItem('stc_token')
const API_PREFIX = '/api'

export const authApi = axios.create({ baseURL: `${API_PREFIX}/auth` })

export const citizenApi = axios.create({ baseURL: `${API_PREFIX}/citizen` })
citizenApi.interceptors.request.use(c => { c.headers.Authorization = `Bearer ${token()}`; return c })

export const policeApi = axios.create({ baseURL: `${API_PREFIX}/police` })
policeApi.interceptors.request.use(c => { c.headers.Authorization = `Bearer ${token()}`; return c })

export const adminApi = axios.create({ baseURL: `${API_PREFIX}/admin` })
adminApi.interceptors.request.use(c => { c.headers.Authorization = `Bearer ${token()}`; return c })
