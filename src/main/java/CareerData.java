public class CareerData {
    private int userId;
    private String resume;
    private String currentRole;
    private String targetRole;
    private int experienceYears;
    private String skills;
    private int desiredSalary;

    public CareerData(
            int userId,
            String resume,
            String currentRole,
            String targetRole,
            int experienceYears,
            String skills,
            int desiredSalary
    ) {
        this.userId = userId;
        this.resume = resume;
        this.currentRole = currentRole;
        this.targetRole = targetRole;
        this.experienceYears = experienceYears;
        this.skills = skills;
        this.desiredSalary = desiredSalary;
    }

    public int getUserId() {
        return userId;
    }

    public String getResume() {
        return resume;
    }

    public String getCurrentRole() {
        return currentRole;
    }

    public String getTargetRole() {
        return targetRole;
    }

    public int getExperienceYears() {
        return experienceYears;
    }

    public String getSkills() {
        return skills;
    }

    public int getDesiredSalary() {
        return desiredSalary;
    }
}