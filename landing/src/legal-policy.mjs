// Complete these operational statements with the owner's approved production policy.
// They are public text, not secrets. Empty values keep legal pages marked as drafts.
export const legalPolicy = {
  updatedAt: "2026-12-05",
  hosting: "",
  legalBasis: "",
  internationalTransfers: "",
  accountRetention: "",
  subscriptionRetention: "",
  commercialRetention: "",
  statisticsRetention: "",
  backupRetention: "",
  requestHandling: "",
};

export function legalPublicationErrors(config) {
  return [
    !config.legalOwner && "PUBLIC_LEGAL_OWNER",
    !config.legalCountry && "PUBLIC_LEGAL_COUNTRY",
    !config.supportEmail && "PUBLIC_SUPPORT_EMAIL",
    ...Object.entries(legalPolicy)
      .filter(([, text]) => !text.trim())
      .map(([field]) => `src/legal-policy.mjs: ${field}`),
  ].filter(Boolean);
}
