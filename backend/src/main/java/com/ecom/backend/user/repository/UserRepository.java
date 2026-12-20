package  com.ecom.backend.user.repository;

import org.springframework.data.mongodb.core.query.Query;
import com.ecom.backend.user.model.User;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.stereotype.Repository;

@Repository
public  class UserRepository{
    private static final String COLLECTION =  "users";
    private  final MongoTemplate mongoTemplate ;
    // constructor for this auto putting when this class is loaded 
    public UserRepository(MongoTemplate mongoTemplate){
        this.mongoTemplate = mongoTemplate ;
    }
    // query for finding   
    public User findByEmail(String email) {

        Query query = Query.query(
                Criteria.where("email").is(email)
        );
        System.out.println(" user Query for finding is run ");
        return mongoTemplate.findOne(query, User.class, COLLECTION);
    }
    // query for checking is email is found or not 
    public boolean existByEmail(String Email){
        Query query = Query.query(
            Criteria.where("email").is(Email)
        );
        System.out.println("user query of finding is run "); 
        return mongoTemplate.exists(query, User.class, COLLECTION);
    }
    //  query  for saving 
    public User save (User user ){
        System.out.println("User query for inserting is run ");
        return mongoTemplate.insert(user);
    }
}
