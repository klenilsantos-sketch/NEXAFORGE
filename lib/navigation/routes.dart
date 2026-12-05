class Routes {
  // Área Pública/Comercial (Vitrine de Veículos — isolada da área interna)
  static const String vehicleHome = 'vehicle_home';
  static const String vehicleCatalog = 'vehicle_catalog';
  static const String vehicleDetails = 'vehicle_details';
  static const String vehicleContact = 'vehicle_contact';
  static const String vehicleSettings = 'vehicle_settings';

  // Área Interna Técnica (Acessada exclusivamente via Configurações da loja -> Fazer Backup)
  static const String home = 'home';
  static const String imageEditor = 'image_editor';
  static const String selection = 'selection';
  static const String refinement = 'refinement';
  static const String generation = 'generation';
  static const String promptStudio = 'prompt_studio';
  static const String history = 'history';
  static const String settings = 'settings';
  static const String settingsBackups = 'settings_backups';
  static const String customization = 'customization';

  static const Set<String> storePrimaryRoutes = {
    vehicleHome,
    vehicleCatalog,
    vehicleContact,
    vehicleSettings,
  };

  static const Set<String> storeRoutes = {
    vehicleHome,
    vehicleCatalog,
    vehicleDetails,
    vehicleContact,
    vehicleSettings,
  };

  static const Set<String> internalPrimaryRoutes = {
    home,
    imageEditor,
    generation,
    settings,
  };

  static const Set<String> internalRoutes = {
    home,
    imageEditor,
    selection,
    refinement,
    generation,
    promptStudio,
    history,
    settings,
    settingsBackups,
    customization,
  };

  static String titleFor(String route) {
    switch (route) {
      case vehicleHome:
        return 'AutoVitrine Nexa';
      case vehicleCatalog:
        return 'Catálogo de Veículos';
      case vehicleDetails:
        return 'Detalhes do Veículo';
      case vehicleContact:
        return 'Atendimento da Loja';
      case vehicleSettings:
        return 'Configurações da Loja';
      case home:
        return 'NexaForge Studio';
      case imageEditor:
        return 'Editor de Imagem';
      case selection:
        return 'IA 1 · Seleção de Regiões';
      case refinement:
        return 'IA 2 · Refinamento de Máscara';
      case generation:
        return 'Motor de Geração Neural';
      case promptStudio:
        return 'Prompt Studio';
      case history:
        return 'Histórico de Gerações';
      case settings:
        return 'Configurações Técnicas';
      case settingsBackups:
        return 'Backups SHA-256';
      case customization:
        return 'Restrições & Personalização';
      default:
        return 'NexaForge Studio';
    }
  }
}
