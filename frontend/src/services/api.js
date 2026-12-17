
import axios from 'axios';

const apiBase = import.meta.env.VITE_API_URL || '/api';

// Resolve relative API URL using the current frontend origin.
const apiOrigin = new URL(apiBase, window.location.origin).origin;

export const api = axios.create({
  baseURL: apiBase
});

api.interceptors.request.use((config) => {
  const base = new URL(
    config.baseURL || apiBase,
    window.location.origin
  );

  const requestUrl = new URL(config.url || '', base);

  // Never send the app's bearer token to external S3 URLs.
  if (requestUrl.origin !== apiOrigin) {
    if (config.headers?.delete) {
      config.headers.delete('Authorization');
    } else if (config.headers) {
      delete config.headers.Authorization;
    }

    return config;
  }

  const token = localStorage.getItem('token');

  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }

  return config;
});

export const request = (method, url, data, config) =>
  api({
    method,
    url,
    data,
    ...config
  }).then((response) => response.data);
