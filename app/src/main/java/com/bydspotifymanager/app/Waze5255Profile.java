package com.bydspotifymanager.app;

import java.security.MessageDigest;

/** Exact 5.25.5.0 / 1030738 shipped binary profile; no offset or signature fallback. */
final class Waze5255Profile {
    static final String VERSION = "5.25.5.0";
    static final long VERSION_CODE = 1030738L;
    static final String BASE_SHA256 = "c06f037edcd02dea627270109d1a1bfebc702acb11879afd5cb6deb0a4a77f98";
    private Waze5255Profile() {}

    static void verifyOriginalDex(String name, byte[] data) throws Exception {
        String expected;
        int length;
        switch (name) {
            case "classes5.dex": expected = "bb9c11ca49588dc8557065633eb36b9d361f13c1c976596d2cac162f4335a253"; length = 6791740; break;
            case "classes6.dex": expected = "ab7ca44c49a18c64d6597ae345b31f1339e5d34916b42cfe9f04e43ffc893dc6"; length = 5978644; break;
            case "classes7.dex": expected = "164739f19f54c3beb49b46c8e7235f67a1df4d63d4bc61e04c6794b48cca09bc"; length = 8047896; break;
            default: throw new IllegalArgumentException("Unexpected Waze 5.25.5.0 DEX " + name);
        }
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder actual = new StringBuilder(64);
        for (byte value : hash) actual.append(String.format(java.util.Locale.ROOT, "%02x", value));
        if (data.length != length || !expected.equals(actual.toString())) {
            throw new IllegalArgumentException("Waze 5.25.5.0 original " + name + " does not match its exact binary profile.");
        }
    }

    static final String[][] CLASSES5 = {
        // MainMapGeometry.copy default carIndicationToBottom = height / 5; Lcom/waze/map/main/x;->h.
        { "0x4674cc", "dd09104038090400528fbc9901f7",
          "5287b699db070705000000000000" },
        // MainMapGeometry.leftMargin getter = 0; Lcom/waze/map/main/x;->d.
        { "0x467540", "5200b999",
          "13000000" },
    };

    static final String[][] CLASSES6 = {
        // Audio SDK Show on map defaults OFF at startup; Lcom/waze/main_screen/audio_sdk_button/presentation/AudioSdkButtonStateHolder$Factory$Config;-><init>.
        { "0x367740", "7010dbf602006200e60b6e100a2d00000c001a0178647120d9f010005b20aa310e00",
          "7010dbf602006200e60b62011a486e20022d10006e100a2d00000c005b20aa310e00" },
        // Stable layout semantic site 2; Lcom/waze/main_screen/o/bq;->I.
        { "0x38a370", "1516803f",
          "1516e63e" },
        // Stable layout semantic site 3; Lcom/waze/main_screen/o/bq;->Z.
        { "0x38ce7c", "3d030400",
          "00000000" },
        // Stable layout semantic site 4; Lcom/waze/main_screen/o/bq;->Z.
        { "0x38ce8e", "3c070300",
          "00000000" },
        // Stable layout semantic site 5; Lcom/waze/main_screen/o/bn;->L.
        { "0x390f1c", "8229150a003fc8a9150a80417220df04ab000a0522000e1d7110e0f009000a041207",
          "db04010500000000150a80417220df04ab000a0522000e1d01470000000000000000" },
        // Stable layout semantic site 6; Lcom/waze/main_screen/s/an;->f.
        { "0x3a4488", "3d020500",
          "00000000" },
        // Stable layout semantic site 7; Lcom/waze/main_screen/s/an;->f.
        { "0x3a44b0", "1516803f",
          "1516e63e" },
        // Stable layout semantic site 8; Lcom/waze/main_screen/s/an;->f.
        { "0x3a451c", "3d010500",
          "00000000" },
        // Stable layout semantic site 11; Lcom/waze/map/fw;->B.
        { "0x3cb99a", "12057130e9f056010a05",
          "1405295c0f3f00000000" },
        // Stable layout semantic site 12; Lcom/waze/main_screen/o/bq;->Y.
        { "0x38caaa", "0754076512060178120701891208021009001209081e040002011000072408022200",
          "081e0500076501711206150880417130650365080c05120712081209072408022200" },
        // Stable layout semantic site 15; Lcom/waze/main_screen/s/an;->O.
        { "0x3a6bbe", "620051001f00aa0171407b03b05f0c001233120a71558603503a0c00",
          "6200510071407b03b05f0c001503804171306503b0030c00120a1233" },
        // Stable layout semantic site 16; Lcom/waze/main_screen/s/an;->P.
        { "0x3a7140", "15150700951504151f0811220213150002150d00020d13000213040007b402160c00080b1c0007ac078a07181211",
          "1f0811220213040002150d0007b402160c00080b1c0007ac078a0718120d1501804171306503d8010c0812110000" },
        // Speedometer sizing/offset/factory, preserve stock downstream branches; Lcom/waze/main_screen/h/a/d;->e.
        { "0x37984e", "7100e90300000a023802080012f21a037d577140eb0301327210ce230c000c0212061237120312047706000402000c016202ce457130c1ed2b030c02150390c1150440c17130650332040c037210e00305000c0262044e006e10cf0304000c0433420c0022020e1713040900702052c542007220e70325001f021222",
          "7210ce230c000c0212061237120312047706000402000c016202ce457130c1ed2b030c0215030d3f71407b0332660c02620450006e10140404000c041228715a880342860c02150340c11504c0c17130650332040c0322020e1713040900702052c542001f0212221218000000000000000000000000000000000000" },
        // Remove paired Speedometer trace-end condition after removing trace start; Lcom/waze/main_screen/h/a/d;->e.
        { "0x37991a", "7100e90300000a0e380e09007100ea030000",
          "000000000000000000000000000000000000" },
        // PreDrive map carIndicationToBottom = measuredHeight / 3; Lcom/waze/main_screen/s/an;->P.
        { "0x3a71ca", "7220d1035a000a01b61d",
          "db0509031211b61d0000" },
        // VehicleTypePill 20dp padding: padding-3ABfNKs(Modifier,F), preserving modifier v10; Lcom/waze/main_screen/ac/a/a;->a.
        { "0x3b9bd4", "6201d64512027130c1ed1a020c03",
          "1501a041000071206e031a000c03" },
        // MidDrive ButtonPack +16dp top and changed=0; Lcom/waze/main_screen/o/bq;->aa.
        { "0x38d39c", "e1020006e103000ce1000009dd02027096131302d5338003961313039500001296101300",
          "120215048041713065032d040c0d13100000000000000000000000000000000000000000" },
        // MidDrive Compass keep16dp start and add16dp top; Lcom/waze/main_screen/o/bq;->ap.
        { "0x38f48c", "13170e001318000015138041131400001315000013160000",
          "13170c001318000015138041151480411315000013160000" },
        // PreDrive Compass keep16dp start, add16dp top only landscape p5/v36; Lcom/waze/main_screen/s/an;->U.
        { "0x3a84f8", "620151001f01aa01620350006e101b0403000c03723059031b030c0f13140e001315000015108041131100001312000013130000770772030f00",
          "620f510013140c001315000015108041131100003824040015118041131200001313000000000000000000000000000000000000770772030f00" },
    };

    static final String[][] CLASSES7 = {
        // StartState drawer peek80dp to60dp; Lcom/waze/bw/c/d/cw;->a.
        { "0x4373f8", "380005001500dc420f001500a0420f00",
          "380005001500dc420f00150070420f00" },
    };

    static final String[][] EV_CLASSES6 = {
        // Default EV owned flag: ConfigValues.lambda$static$1457 Boolean.FALSE -> TRUE.
        { "0x153e64", "62001a48",
          "62001b48" },
        // Persist enabled=true and runtime-built CCS_TYPE2; initial state true/singleton(CCS_TYPE2)/emptyList; preserve entire reactive tail.
        { "0x1d96c8", "547054176e10e33500000c01721022f801000c011f01ab226e1099f601000a016e10e43500000c02721022f802000c021f02c72254734e171f03bb222204d72213050a00712098f053000a05702032f754001f04da227210c0f603000c03721054f703000a0538051000721055f703000c051f0541096e10ec3505000c05722044f7540028ed54734f171f04e52271301d0723040c02710091f000000c0322044809704009361432",
          "5470541712116e20e63510001302090023229e2326022a0000002203c822701005f70300120513060900490402056e2007f74300d80505013465f9ff6e100ff703000c026e20e7352000711064f002000c02710091f000000c03220448097040093614322900220000030200090000004300430053005f00540059005000450032000000000000000000000000000000000000000000000000000000000000000000000000000000" },
    };
}
