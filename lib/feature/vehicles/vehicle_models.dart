enum StoreContactChannelType {
  unconfigured('Não configurado'),
  whatsapp('WhatsApp da loja'),
  phone('Telefone'),
  email('E-mail'),
  webLink('Link oficial de atendimento');

  final String label;
  const StoreContactChannelType(this.label);
}

enum VehicleLeadRequestType {
  evaluation('Avaliação do veículo'),
  visit('Agendamento de visita');

  final String label;
  const VehicleLeadRequestType(this.label);
}

enum VehicleCategory {
  all('Todos'),
  cars('Carros'),
  motorcycles('Motos'),
  suv('SUV'),
  sedan('Sedan'),
  hatch('Hatch'),
  picape('Picape'),
  motoSport('Moto Esportiva'),
  motoTrail('Moto Trail');

  final String label;
  const VehicleCategory(this.label);
}

class StoreUiPreferences {
  final bool showMileageInCards;
  final bool highlightFeaturedBanner;
  final String storeTagline;

  const StoreUiPreferences({
    this.showMileageInCards = true,
    this.highlightFeaturedBanner = true,
    this.storeTagline =
        'Showroom multimarcas de carros e motos com atendimento direto e avaliação transparente.',
  });

  StoreUiPreferences copyWith({
    bool? showMileageInCards,
    bool? highlightFeaturedBanner,
    String? storeTagline,
  }) {
    return StoreUiPreferences(
      showMileageInCards: showMileageInCards ?? this.showMileageInCards,
      highlightFeaturedBanner:
          highlightFeaturedBanner ?? this.highlightFeaturedBanner,
      storeTagline: storeTagline ?? this.storeTagline,
    );
  }
}

class VehicleListing {
  static const String heroBannerAsset =
      'assets/images/hero_showroom_cars_1796379780522.jpg';

  final String id;
  final String vehicleKind; // 'Carro' | 'Moto'
  final String brand;
  final String model;
  final String year;
  final String mileageKm;
  final String priceDisplay;
  final String fuelAndTransmission;
  final VehicleCategory category;
  final String colorName;
  final String assetImagePath;
  final List<String> features;
  final List<String> purchaseOptions;
  final String description;
  final List<String> localPhotoPaths;
  final bool isFeatured;
  final bool isFavorite;

  const VehicleListing({
    required this.id,
    required this.vehicleKind,
    required this.brand,
    required this.model,
    required this.year,
    required this.mileageKm,
    required this.priceDisplay,
    required this.fuelAndTransmission,
    required this.category,
    required this.colorName,
    required this.assetImagePath,
    this.features = const [],
    this.purchaseOptions = const [],
    required this.description,
    this.localPhotoPaths = const [],
    this.isFeatured = false,
    this.isFavorite = false,
  });

  String get headline => '$brand $model'.trim();

  VehicleListing copyWith({
    bool? isFavorite,
    List<String>? localPhotoPaths,
  }) {
    return VehicleListing(
      id: id,
      vehicleKind: vehicleKind,
      brand: brand,
      model: model,
      year: year,
      mileageKm: mileageKm,
      priceDisplay: priceDisplay,
      fuelAndTransmission: fuelAndTransmission,
      category: category,
      colorName: colorName,
      assetImagePath: assetImagePath,
      features: features,
      purchaseOptions: purchaseOptions,
      description: description,
      localPhotoPaths: localPhotoPaths ?? this.localPhotoPaths,
      isFeatured: isFeatured,
      isFavorite: isFavorite ?? this.isFavorite,
    );
  }

  static const List<VehicleListing> initialListings = [
    VehicleListing(
      id: 'veh_1',
      vehicleKind: 'Carro',
      brand: 'Toyota',
      model: 'Corolla Cross XRX',
      year: '2024',
      mileageKm: '18.400 km',
      priceDisplay: 'R\$ 174.900',
      fuelAndTransmission: 'Híbrido · Automático CVT',
      category: VehicleCategory.suv,
      colorName: 'Azul Metálico',
      assetImagePath: 'assets/images/car_suv_blue_1796379780850.jpg',
      features: [
        'Teto solar elétrico',
        'Bancos em couro',
        'Assistente de faixa',
        'Multimídia 9"',
      ],
      purchaseOptions: [
        'Compra à vista com entrega programada',
        'Reserva presencial no showroom',
        'Avaliação de veículo na troca',
      ],
      description:
          'SUV híbrido único dono com revisões em concessionária, laudo cautelar aprovado e pacote completo de segurança.',
      isFeatured: true,
    ),
    VehicleListing(
      id: 'veh_2',
      vehicleKind: 'Carro',
      brand: 'Honda',
      model: 'Civic Touring',
      year: '2023',
      mileageKm: '24.100 km',
      priceDisplay: 'R\$ 192.500',
      fuelAndTransmission: 'Híbrido · Automático e-CVT',
      category: VehicleCategory.sedan,
      colorName: 'Prata Lunar',
      assetImagePath: 'assets/images/car_sedan_silver_1796379781091.jpg',
      features: [
        'Som premium',
        'Carregador por indução',
        'Câmera 360°',
        'Chave presencial',
      ],
      purchaseOptions: [
        'Compra à vista com laudo cautelar',
        'Reserva presencial em loja',
        'Troca com avaliação no local',
      ],
      description:
          'Sedan executivo com acabamento refinado, histórico completo de manutenção e baixa quilometragem comprovada.',
      isFeatured: true,
    ),
    VehicleListing(
      id: 'veh_3',
      vehicleKind: 'Moto',
      brand: 'Ducati',
      model: 'Panigale V4 S',
      year: '2024',
      mileageKm: '3.200 km',
      priceDisplay: 'R\$ 168.000',
      fuelAndTransmission: '1.103 cc · Câmbio 6M Quickshifter',
      category: VehicleCategory.motoSport,
      colorName: 'Vermelho Racing',
      assetImagePath: 'assets/images/moto_sport_red_1796379782454.jpg',
      features: [
        'Suspensão Öhlins eletrônica',
        'Freios Brembo Stylema',
        'Controle de tração IMU',
        'Modos de pilotagem',
      ],
      purchaseOptions: [
        'Compra à vista com revisão entregue',
        'Reserva presencial no showroom',
        'Moto seminova na troca após avaliação',
      ],
      description:
          'Superesportiva italiana com pacote eletrônico de pista, revisada no showroom e documentação em dia.',
      isFeatured: true,
    ),
    VehicleListing(
      id: 'veh_4',
      vehicleKind: 'Moto',
      brand: 'BMW',
      model: 'R 1250 GS Adventure',
      year: '2024',
      mileageKm: '7.800 km',
      priceDisplay: 'R\$ 118.900',
      fuelAndTransmission: '1.254 cc Boxer · Cardã 6M',
      category: VehicleCategory.motoTrail,
      colorName: 'Cinza Titânio',
      assetImagePath: 'assets/images/moto_adventure_gray_1796379782706.jpg',
      features: [
        'Painel TFT conectado',
        'Piloto automático',
        'Modos Pro Off-Road',
        'Protetor de motor e carenagem',
      ],
      purchaseOptions: [
        'Compra à vista com vistoria cautelar',
        'Reserva presencial no showroom',
        'Avaliação de carro ou moto na troca',
      ],
      description:
          'Big trail preparada para viagens de longa distância com controle dinâmico de suspensão e histórico comprovado.',
    ),
    VehicleListing(
      id: 'veh_5',
      vehicleKind: 'Carro',
      brand: 'Ford',
      model: 'Ranger Limited V6',
      year: '2024',
      mileageKm: '15.900 km',
      priceDisplay: 'R\$ 298.000',
      fuelAndTransmission: 'Diesel 4x4 · Automática 10M',
      category: VehicleCategory.picape,
      colorName: 'Preto Gales',
      assetImagePath: 'assets/images/car_pickup_black_1796379781721.jpg',
      features: [
        'Tração 4x4 integral',
        'Tela vertical 12"',
        'Piloto adaptativo',
        'Capota marítima',
      ],
      purchaseOptions: [
        'Compra à vista com entrega imediata',
        'Reserva presencial em showroom',
        'Troca avaliada pela loja',
      ],
      description:
          'Picape média V6 topo de linha pronta para uso urbano e estrada, com pacote completo e histórico verificado.',
    ),
  ];
}

class VehicleCommercialRequest {
  final String id;
  final VehicleLeadRequestType type;
  final String vehicleHeadline;
  final String requesterName;
  final String requesterContact;
  final String details;
  final String createdAtIso;

  const VehicleCommercialRequest({
    required this.id,
    required this.type,
    required this.vehicleHeadline,
    required this.requesterName,
    required this.requesterContact,
    required this.details,
    required this.createdAtIso,
  });
}

class StoreBackupRecord {
  final String backupId;
  final String createdAtIso;
  final String sha256;
  final int itemCount;

  const StoreBackupRecord({
    required this.backupId,
    required this.createdAtIso,
    required this.sha256,
    required this.itemCount,
  });
}
