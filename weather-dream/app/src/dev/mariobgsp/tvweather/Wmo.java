package dev.mariobgsp.tvweather;

final class Wmo {
    static final int CLEAR = 0;
    static final int PARTLY = 1;
    static final int CLOUDY = 2;
    static final int FOG = 3;
    static final int DRIZZLE = 4;
    static final int RAIN = 5;
    static final int SNOW = 6;
    static final int THUNDER = 7;

    private Wmo() {
    }

    static int icon(int code) {
        if (code == 0) return CLEAR;
        if (code == 1 || code == 2) return PARTLY;
        if (code == 3) return CLOUDY;
        if (code == 45 || code == 48) return FOG;
        if (code >= 51 && code <= 57) return DRIZZLE;
        if ((code >= 61 && code <= 67) || (code >= 80 && code <= 82)) return RAIN;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return SNOW;
        if (code >= 95) return THUNDER;
        return CLOUDY;
    }

    static String label(int code) {
        switch (code) {
            case 0:
                return "Cerah";
            case 1:
                return "Sebagian besar cerah";
            case 2:
                return "Cerah berawan";
            case 3:
                return "Berawan";
            case 45:
            case 48:
                return "Berkabut";
            case 51:
                return "Gerimis ringan";
            case 53:
                return "Gerimis";
            case 55:
                return "Gerimis lebat";
            case 56:
            case 57:
                return "Gerimis beku";
            case 61:
                return "Hujan ringan";
            case 63:
                return "Hujan";
            case 65:
                return "Hujan lebat";
            case 66:
            case 67:
                return "Hujan beku";
            case 71:
                return "Salju ringan";
            case 73:
                return "Salju";
            case 75:
                return "Salju lebat";
            case 77:
                return "Butiran salju";
            case 80:
                return "Hujan lokal";
            case 81:
                return "Hujan lokal deras";
            case 82:
                return "Hujan lokal sangat deras";
            case 85:
                return "Hujan salju ringan";
            case 86:
                return "Hujan salju lebat";
            case 95:
                return "Badai petir";
            case 96:
            case 99:
                return "Badai petir dan hujan es";
            default:
                return "Cuaca tidak diketahui";
        }
    }
}
