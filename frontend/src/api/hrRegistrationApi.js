import apiClient from './axiosInstance.js'

/**
 * Public self-service HR registration API. Kept in its own module so the
 * public auth pages and the HR review page can be tested independently from
 * the existing authApi mocks.
 */

export function registerHr(payload) {
  return apiClient.post('/auth/hr-registration/register', payload).then((response) => response.data)
}

export function verifyHrEmail(token) {
  return apiClient.post('/auth/hr-registration/verify', { token }).then((response) => response.data)
}

export function resendHrVerification(workEmail) {
  return apiClient
    .post('/auth/hr-registration/resend', { workEmail })
    .then((response) => response.data)
}

export function listHrRegistrations(status) {
  const params = status ? { status } : undefined
  return apiClient
    .get('/admin/hr-registrations', { params })
    .then((response) => response.data)
}

export function approveHrRegistration(registrationId, employeeCode) {
  const body = employeeCode && employeeCode.trim()
    ? { employeeCode: employeeCode.trim() }
    : {}
  return apiClient
    .post(`/admin/hr-registrations/${registrationId}/approve`, body)
    .then((response) => response.data)
}

export function rejectHrRegistration(registrationId, reason) {
  const body = reason && reason.trim() ? { reason: reason.trim() } : {}
  return apiClient
    .post(`/admin/hr-registrations/${registrationId}/reject`, body)
    .then((response) => response.data)
}
