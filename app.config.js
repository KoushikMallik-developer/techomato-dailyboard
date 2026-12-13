// Adds the Firebase Android config (google-services.json) when it is available, so Android builds can get a push token.
// Locally: put google-services.json in the project folder (it is git-ignored). On EAS: upload it as a file environment variable
// named GOOGLE_SERVICES_JSON. Without it the app still builds and works; only server push notifications are off on Android.
const fs = require("fs");

module.exports = ({ config }) => {
  const file = process.env.GOOGLE_SERVICES_JSON || (fs.existsSync("./google-services.json") ? "./google-services.json" : undefined);
  return file ? { ...config, android: { ...config.android, googleServicesFile: file } } : config;
};
