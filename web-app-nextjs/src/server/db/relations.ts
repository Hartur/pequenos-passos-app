// Gerado por `npm run db:pull` a partir das migrações Flyway de backend-api/. Não edite à mão.
import { relations } from "drizzle-orm/relations";
import { userAccountInApp, refreshTokenInApp, subscriptionInApp, habitInApp, habitGoalHistoryInApp, dataExportRequestInApp, passwordResetTokenInApp, emailConfirmationTokenInApp, habitLogInApp, syncTombstoneInApp } from "./schema";

export const refreshTokenInAppRelations = relations(refreshTokenInApp, ({one}) => ({
	userAccountInApp: one(userAccountInApp, {
		fields: [refreshTokenInApp.accountId],
		references: [userAccountInApp.id]
	}),
}));

export const userAccountInAppRelations = relations(userAccountInApp, ({many}) => ({
	refreshTokenInApps: many(refreshTokenInApp),
	subscriptionInApps: many(subscriptionInApp),
	dataExportRequestInApps: many(dataExportRequestInApp),
	passwordResetTokenInApps: many(passwordResetTokenInApp),
	emailConfirmationTokenInApps: many(emailConfirmationTokenInApp),
	habitInApps: many(habitInApp),
	syncTombstoneInApps: many(syncTombstoneInApp),
}));

export const subscriptionInAppRelations = relations(subscriptionInApp, ({one}) => ({
	userAccountInApp: one(userAccountInApp, {
		fields: [subscriptionInApp.accountId],
		references: [userAccountInApp.id]
	}),
}));

export const habitGoalHistoryInAppRelations = relations(habitGoalHistoryInApp, ({one}) => ({
	habitInApp: one(habitInApp, {
		fields: [habitGoalHistoryInApp.habitId],
		references: [habitInApp.id]
	}),
}));

export const habitInAppRelations = relations(habitInApp, ({one, many}) => ({
	habitGoalHistoryInApps: many(habitGoalHistoryInApp),
	userAccountInApp: one(userAccountInApp, {
		fields: [habitInApp.accountId],
		references: [userAccountInApp.id]
	}),
	habitLogInApps: many(habitLogInApp),
}));

export const dataExportRequestInAppRelations = relations(dataExportRequestInApp, ({one}) => ({
	userAccountInApp: one(userAccountInApp, {
		fields: [dataExportRequestInApp.accountId],
		references: [userAccountInApp.id]
	}),
}));

export const passwordResetTokenInAppRelations = relations(passwordResetTokenInApp, ({one}) => ({
	userAccountInApp: one(userAccountInApp, {
		fields: [passwordResetTokenInApp.accountId],
		references: [userAccountInApp.id]
	}),
}));

export const emailConfirmationTokenInAppRelations = relations(emailConfirmationTokenInApp, ({one}) => ({
	userAccountInApp: one(userAccountInApp, {
		fields: [emailConfirmationTokenInApp.accountId],
		references: [userAccountInApp.id]
	}),
}));

export const habitLogInAppRelations = relations(habitLogInApp, ({one}) => ({
	habitInApp: one(habitInApp, {
		fields: [habitLogInApp.habitId],
		references: [habitInApp.id]
	}),
}));

export const syncTombstoneInAppRelations = relations(syncTombstoneInApp, ({one}) => ({
	userAccountInApp: one(userAccountInApp, {
		fields: [syncTombstoneInApp.accountId],
		references: [userAccountInApp.id]
	}),
}));