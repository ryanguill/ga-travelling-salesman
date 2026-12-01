package com;

record ZipLocation(String zipcode, String city, String state, double latitude, double longitude, String id) {
	public static double getLatLongDistance(double lat1, double lng1, double lat2, double lng2) {
		double pi80 = Math.PI / 180;
		lat1 *= pi80;
		lng1 *= pi80;
		lat2 *= pi80;
		lng2 *= pi80;

		double earthRadius = 6372.797; // mean radius of Earth in km
		double dlat = lat2 - lat1;
		double dlng = lng2 - lng1;
		double a = Math.sin(dlat / 2) * Math.sin(dlat / 2) + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dlng / 2) * Math.sin(dlng / 2);
		double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));

		return earthRadius * c;
	}

}
