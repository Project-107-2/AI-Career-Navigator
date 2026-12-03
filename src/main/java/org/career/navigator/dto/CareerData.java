package org.career.navigator.dto;

public record CareerData(String resume,String currentRole,Integer experienceYears,String skills,Integer desiredSalary) {
    public CareerData {
        if (experienceYears==null || experienceYears<0 || desiredSalary==null || desiredSalary<0)
            throw new IllegalArgumentException("Invalid experience or desired salary");
        if(resume==null || currentRole==null || skills==null)
            throw new IllegalArgumentException("Missing career profile fields");
    }
}
