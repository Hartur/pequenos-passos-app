export interface ApiProblem { title?: string; detail?: string; code?: string; }
export interface AccountResponse { id: string; email: string; displayName: string | null; timezone: string; emailConfirmed: boolean; createdAt: string; updatedAt: string; }
