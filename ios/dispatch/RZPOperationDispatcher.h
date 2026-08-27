#import <Foundation/Foundation.h>

#import "../lifecycle/RZPSettlement.h"

NS_ASSUME_NONNULL_BEGIN

typedef void (^RZPOperationHandler)(NSDictionary<NSString *, id> *payload,
                                    RZPSettlement *settlement);

@interface RZPOperationDispatcher : NSObject

- (instancetype)initWithHandlers:(NSDictionary<NSString *, RZPOperationHandler> *)handlers
    NS_DESIGNATED_INITIALIZER;
- (instancetype)init NS_UNAVAILABLE;

- (void)dispatchOperation:(NSString *)operation
              payloadJson:(NSString *)payloadJson
                   target:(id<RZPSettlementTarget>)target;

@end

NS_ASSUME_NONNULL_END
