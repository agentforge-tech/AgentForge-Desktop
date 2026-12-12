export const manageSystemConf =
  typeof __MANAGE_SYSTEM_CONF__ === "undefined"
    ? { isOpen: false, baseUrl: "" }
    : __MANAGE_SYSTEM_CONF__;
